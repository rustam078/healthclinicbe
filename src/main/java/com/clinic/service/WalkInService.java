package com.clinic.service;

import com.clinic.dto.PageResponse;
import com.clinic.dto.SearchFilter;
import com.clinic.dto.StatusChangeDto;
import com.clinic.dto.WalkInRequestDto;
import com.clinic.dto.WalkInResponseDto;
import com.clinic.entity.Doctor;
import com.clinic.entity.WalkInRequest;
import com.clinic.enums.WalkInResponseType;
import com.clinic.enums.WalkInStatus;
import com.clinic.exception.BusinessException;
import com.clinic.mapper.WalkInMapper;
import com.clinic.repository.DoctorRepository;
import com.clinic.repository.Specs;
import com.clinic.repository.WalkInRequestRepository;
import com.clinic.util.CodeGenerator;
import com.clinic.util.CodeGenerator.CodeType;
import com.clinic.util.Enums;
import com.clinic.util.WorkflowStatus;

import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.Order;
import jakarta.persistence.criteria.Root;
import lombok.RequiredArgsConstructor;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/** Guest / walk-in visits that do not require patient registration or daily appointment tokens. */
@Service
@RequiredArgsConstructor
public class WalkInService {

    private static final String TYPE = "WALK_IN";

    private final WalkInRequestRepository repository;
    private final DoctorRepository doctorRepository;
    private final WalkInMapper mapper;
    private final CrudSupport crud;
    private final PatientService patientService;
    private final SettingsService settingsService;
    private final ActivityService activityService;
    private final CodeGenerator codeGenerator;

    @Transactional(readOnly = true)
    public PageResponse<WalkInRequestDto> page(SearchFilter filter) {
        return crud.page(repository, Specs.all(filterSpec(filter), statusOrder()), filter.toUnsortedPageable(), mapper::toDto);
    }

    @Transactional(readOnly = true)
    public WalkInRequestDto get(Long id) {
        return mapper.toDto(find(id));
    }

    @Transactional
    public WalkInRequestDto create(WalkInRequestDto dto) {
        WalkInRequest entity = mapper.toEntity(dto);
        entity.setGuestName(dto.getGuestName().trim());
        entity.setGuestPhone(blankToNull(dto.getGuestPhone()));
        String purpose = blankToNull(dto.getPurpose());
        if (purpose != null && purpose.length() > 100) {
            throw BusinessException.badRequest("Purpose must be at most 100 characters");
        }
        entity.setPurpose(purpose);
        if (dto.getPatientId() != null) {
            entity.setPatient(patientService.find(dto.getPatientId()));
        }
        entity.setDoctor(resolveDoctor(dto.getDoctorId()));
        entity.setVisitDate(dto.getVisitDate() != null ? dto.getVisitDate() : LocalDate.now());
        entity.setRequestCode(codeGenerator.next(CodeType.WALK_IN));
        entity.setStatus(WalkInStatus.PENDING);
        return mapper.toDto(saveAndLog(entity, "CREATED", "Walk-in guest request created for " + entity.getGuestName()));
    }

    @Transactional
    public WalkInRequestDto respond(Long id, WalkInResponseDto response) {
        WalkInRequest entity = find(id);
        WalkInStatus requested = response.getStatus();
        if (requested != WalkInStatus.ACCEPTED && requested != WalkInStatus.DEFERRED && requested != WalkInStatus.DECLINED) {
            throw BusinessException.badRequest("Doctor response must be Accepted, Deferred, or Declined");
        }
        WalkInStatus validated = WorkflowStatus.transition(entity.getStatus(), WalkInStatus.class, requested.name());
        boolean autoCheckIn = validated == WalkInStatus.ACCEPTED && response.getResponseType() == WalkInResponseType.IMMEDIATE;
        WalkInStatus next = autoCheckIn ? WalkInStatus.CHECKED_IN : validated;
        entity.setStatus(next);
        LocalDateTime now = LocalDateTime.now().withNano(0);
        if (next == WalkInStatus.ACCEPTED || next == WalkInStatus.CHECKED_IN) {
            entity.setAcceptedAt(now);
        }
        if (next == WalkInStatus.CHECKED_IN) {
            entity.setCheckedInAt(now);
        }
        entity.setDoctorNote(blankToNull(response.getDoctorNote()));
        applySchedule(entity, next, response);
        return mapper.toDto(saveAndLog(entity, "RESPONDED", describeResponse(entity)));
    }

    @Transactional
    public WalkInRequestDto updateNote(Long id, String note) {
        WalkInRequest entity = find(id);
        if (entity.getStatus() == WalkInStatus.COMPLETED
                || entity.getStatus() == WalkInStatus.CANCELLED
                || entity.getStatus() == WalkInStatus.DECLINED) {
            throw BusinessException.conflict("Notes can only be updated while the guest visit is active");
        }
        entity.setDoctorNote(blankToNull(note));
        return mapper.toDto(saveAndLog(entity, "NOTE_UPDATED", "doctor note updated"));
    }

    @Transactional
    public WalkInRequestDto changeStatus(Long id, StatusChangeDto change) {
        WalkInRequest entity = find(id);
        WalkInStatus requested = Enums.require(WalkInStatus.class, change.status());
        if (requested != WalkInStatus.CHECKED_IN && requested != WalkInStatus.COMPLETED && requested != WalkInStatus.CANCELLED) {
            throw BusinessException.badRequest("Use doctor respond endpoint to accept, defer, or decline");
        }
        entity.setStatus(WorkflowStatus.transition(entity.getStatus(), WalkInStatus.class, requested.name()));
        LocalDateTime now = LocalDateTime.now().withNano(0);
        if (requested == WalkInStatus.CHECKED_IN) {
            entity.setCheckedInAt(now);
        } else if (requested == WalkInStatus.COMPLETED) {
            entity.setCompletedAt(now);
        }
        return mapper.toDto(saveAndLog(entity, "STATUS_CHANGED", "marked " + Enums.label(entity.getStatus()).toLowerCase()));
    }

    private WalkInRequest find(Long id) {
        return crud.find(repository, id, "Walk-in request");
    }

    private Doctor resolveDoctor(Long doctorId) {
        if (doctorId == null) {
            return settingsService.clinicDoctor();
        }
        Doctor doctor = crud.find(doctorRepository, doctorId, "Doctor");
        if (!doctor.isActive()) {
            throw BusinessException.badRequest("Selected doctor is inactive");
        }
        return doctor;
    }

    private void applySchedule(WalkInRequest entity, WalkInStatus next, WalkInResponseDto response) {
        if (next == WalkInStatus.DECLINED) {
            entity.setResponseType(null);
            entity.setEstimatedWaitMinutes(null);
            entity.setExpectedDate(null);
            entity.setExpectedAt(null);
            return;
        }
        WalkInResponseType type = response.getResponseType();
        if (type == null) {
            if (next == WalkInStatus.DEFERRED && response.getExpectedDate() == null
                    && response.getExpectedTime() == null && response.getEstimatedWaitMinutes() == null) {
                entity.setResponseType(null);
                entity.setEstimatedWaitMinutes(null);
                entity.setExpectedDate(null);
                entity.setExpectedAt(null);
                return;
            }
            type = WalkInResponseType.CUSTOM;
        }
        entity.setResponseType(type);
        LocalDate today = LocalDate.now();
        switch (type) {
            case IMMEDIATE -> {
                entity.setEstimatedWaitMinutes(0);
                entity.setExpectedDate(today);
                entity.setExpectedAt(null);
            }
            case WAIT_10_MIN, WAIT_20_MIN, WAIT_30_MIN, WAIT_60_MIN -> {
                int mins = type.defaultMinutes();
                entity.setEstimatedWaitMinutes(mins);
                entity.setExpectedDate(today);
                entity.setExpectedAt(LocalDateTime.now().plusMinutes(mins).withNano(0));
            }
            case TOMORROW -> {
                LocalDate tomorrow = today.plusDays(1);
                entity.setEstimatedWaitMinutes(null);
                entity.setExpectedDate(tomorrow);
                entity.setExpectedAt(response.getExpectedTime() != null ? tomorrow.atTime(response.getExpectedTime()) : null);
            }
            case CUSTOM -> applyCustomSchedule(entity, today, response);
        }
    }

    private void applyCustomSchedule(WalkInRequest entity, LocalDate today, WalkInResponseDto response) {
        if (response.getEstimatedWaitMinutes() != null) {
            int mins = response.getEstimatedWaitMinutes();
            entity.setEstimatedWaitMinutes(mins);
            entity.setExpectedDate(today);
            entity.setExpectedAt(LocalDateTime.now().plusMinutes(mins).withNano(0));
            return;
        }
        if (response.getExpectedDate() == null && response.getExpectedTime() == null) {
            throw BusinessException.badRequest("Provide wait minutes, a date, or a time");
        }
        LocalDate target = response.getExpectedDate() != null ? response.getExpectedDate() : today;
        if (target.isBefore(today)) {
            throw BusinessException.badRequest("Expected date cannot be in the past");
        }
        LocalDateTime expectedAt = response.getExpectedTime() != null ? target.atTime(response.getExpectedTime()) : null;
        if (expectedAt != null && expectedAt.isBefore(LocalDateTime.now())) {
            throw BusinessException.badRequest("Expected time cannot be in the past");
        }
        entity.setEstimatedWaitMinutes(null);
        entity.setExpectedDate(target);
        entity.setExpectedAt(expectedAt);
    }

    private Specification<WalkInRequest> filterSpec(SearchFilter filter) {
        return Specs.all(
                Specs.containsAny(filter.getSearch(), "requestCode", "guestName", "guestPhone", "patient.patientCode"),
                Specs.eq("status", Enums.parse(WalkInStatus.class, filter.getStatus())),
                Specs.eq("doctor.id", filter.getDoctorId()),
                dateMatches(filter.getFrom(), filter.getTo()));
    }

    /** Includes walk-ins created in the period OR scheduled/expected to visit in the period (e.g. Tomorrow). */
    private Specification<WalkInRequest> dateMatches(LocalDate from, LocalDate to) {
        if (from == null && to == null) {
            return null;
        }
        Specification<WalkInRequest> byVisitDate = Specs.dateBetween("visitDate", from, to);
        Specification<WalkInRequest> byExpectedDate = Specs.dateBetween("expectedDate", from, to);
        return (root, query, cb) -> cb.or(byVisitDate.toPredicate(root, query, cb), byExpectedDate.toPredicate(root, query, cb));
    }

    private Specification<WalkInRequest> statusOrder() {
        return (root, query, cb) -> {
            if (!Long.class.equals(query.getResultType())) {
                query.orderBy(queueOrders(root, cb));
            }
            return null;
        };
    }

    private List<Order> queueOrders(Root<WalkInRequest> root, CriteriaBuilder cb) {
        var rank = cb.<Integer>selectCase()
                .when(cb.equal(root.get("status"), WalkInStatus.PENDING), 0)
                .when(cb.equal(root.get("status"), WalkInStatus.CHECKED_IN), 1)
                .when(cb.equal(root.get("status"), WalkInStatus.ACCEPTED), 2)
                .when(cb.equal(root.get("status"), WalkInStatus.DEFERRED), 3)
                .when(cb.equal(root.get("status"), WalkInStatus.COMPLETED), 4)
                .when(cb.equal(root.get("status"), WalkInStatus.DECLINED), 5)
                .otherwise(6);
        return List.of(cb.asc(rank), cb.desc(root.get("createdAt")), cb.desc(root.get("id")));
    }

    private WalkInRequest saveAndLog(WalkInRequest entity, String action, String description) {
        WalkInRequest saved = crud.save(repository, entity);
        Long patientId = saved.getPatient() != null ? saved.getPatient().getId() : null;
        activityService.log(TYPE, saved.getId(), patientId, action,
                "Walk-in " + saved.getRequestCode() + " (" + saved.getGuestName() + ") " + description);
        return saved;
    }

    private String describeResponse(WalkInRequest entity) {
        String base = Enums.label(entity.getStatus()).toLowerCase();
        if (entity.getResponseType() != null) {
            return base + " (" + Enums.label(entity.getResponseType()).toLowerCase() + ")";
        }
        return base;
    }

    private String blankToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
