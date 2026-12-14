package com.clinic.service;

import com.clinic.dto.AppointmentDto;
import com.clinic.dto.DeleteRequestDto;
import com.clinic.dto.PageResponse;
import com.clinic.dto.ReportDto;
import com.clinic.dto.SearchFilter;
import com.clinic.dto.StatusChangeDto;
import com.clinic.entity.Appointment;
import com.clinic.entity.AppointmentDeleteRequest;
import com.clinic.entity.Doctor;
import com.clinic.entity.IpdAdmission;
import com.clinic.enums.AppointmentStatus;
import com.clinic.enums.AppointmentType;
import com.clinic.enums.DeleteRequestStatus;
import com.clinic.enums.IpdStatus;
import com.clinic.enums.PaymentMethod;
import com.clinic.enums.PriorityStatus;
import com.clinic.exception.BusinessException;
import com.clinic.mapper.AppointmentMapper;
import com.clinic.repository.AppointmentRepository;
import com.clinic.repository.DeleteRequestRepository;
import com.clinic.repository.IpdAdmissionRepository;
import com.clinic.repository.ReportQueries;
import com.clinic.repository.Specs;
import com.clinic.util.CodeGenerator;
import com.clinic.util.CodeGenerator.CodeType;
import com.clinic.util.CurrentUser;
import com.clinic.util.Dates;
import com.clinic.util.Enums;
import com.clinic.util.WorkflowStatus;

import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.Order;
import jakarta.persistence.criteria.Root;
import lombok.RequiredArgsConstructor;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.YearMonth;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Appointment module: the walk-in queue (token order), automatic visit type and fee,
 * reports, and delete requests (staff ask, an authorised user approves and the booking is removed).
 */
@Service
@RequiredArgsConstructor
public class AppointmentService {

    private static final String TYPE = "APPOINTMENT";
    private static final String REQUEST_TYPE = "DELETE_REQUEST";
    /** Reports list newest first; matches the (appointment_date, token_number) index, so years of data stay fast. */
    private static final String REPORT_SORT = "appointmentDate,desc;tokenNumber,desc";

    private final AppointmentRepository repository;
    private final DeleteRequestRepository requestRepository;
    private final IpdAdmissionRepository ipdAdmissionRepository;
    private final AppointmentMapper mapper;
    private final CrudSupport crud;
    private final PatientService patientService;
    private final SettingsService settingsService;
    private final PaymentTransactionService transactionService;
    private final ActivityService activityService;
    private final CodeGenerator codeGenerator;
    private final ReportQueries reportQueries;

    // ---- queue ----------------------------------------------------------------------

    /** Without an explicit sort the list is the queue: waiting patients first, admitted next, completed last. */
    @Transactional(readOnly = true)
    public PageResponse<AppointmentDto> page(SearchFilter filter) {
        Specification<Appointment> spec = filter.hasSort() ? filterSpec(filter) : Specs.all(filterSpec(filter), queueOrder());
        var pageable = filter.hasSort() ? filter.toPageable("appointmentDate,desc") : filter.toUnsortedPageable();
        return enrichQueue(crud.page(repository, spec, pageable, mapper::toDto));
    }

    @Transactional(readOnly = true)
    public AppointmentDto get(Long id) {
        AppointmentDto dto = mapper.toDto(find(id));
        dto.setDeletePending(requestRepository.existsByAppointmentIdAndStatus(id, DeleteRequestStatus.PENDING));
        if (dto.getPatientId() != null) {
            ipdAdmissionRepository.findFirstByPatientIdAndStatusAndDeletedFalse(dto.getPatientId(), IpdStatus.ADMITTED)
                    .ifPresent(ipd -> {
                        dto.setActiveIpdId(ipd.getId());
                        dto.setActiveIpdCode(ipd.getIpdCode());
                    });
        }
        return dto;
    }

    public Appointment find(Long id) {
        return crud.find(repository, id, "Appointment");
    }

    // ---- booking ----------------------------------------------------------------------

    /** Books a walk-in: patient (new or existing), clinic doctor, next token, automatic type and fee. */
    @Transactional
    public AppointmentDto book(AppointmentDto dto) {
        Appointment appointment = mapper.toEntity(dto);
        appointment.setPatient(patientService.forBooking(dto.getPatientId(), dto.getPatient()));
        appointment.setDoctor(settingsService.clinicDoctor());
        LocalDate today = LocalDate.now();
        if (appointment.getAppointmentDate() == null) {
            appointment.setAppointmentDate(today);
        }
        LocalDate maxDate = YearMonth.from(today).plusMonths(1).atEndOfMonth();
        if (appointment.getAppointmentDate().isBefore(today)) {
            throw BusinessException.badRequest("Appointment date cannot be in the past");
        }
        if (appointment.getAppointmentDate().isAfter(maxDate)) {
            throw BusinessException.badRequest("Appointments can only be booked up to " + Dates.display(maxDate));
        }
        if (ipdAdmissionRepository.existsByPatientIdAndStatusAndDeletedFalse(appointment.getPatient().getId(), IpdStatus.ADMITTED)) {
            throw BusinessException.conflict(appointment.getPatient().getFullName() + " is currently admitted in IPD");
        }
        ensureNotAlreadyQueued(appointment);
        applyVisit(appointment, visitFor(appointment.getPatient().getId(), appointment.getAppointmentDate(), appointment.getDoctor()));
        appointment.setPaymentMethod(dto.getPaymentMethod() != null ? dto.getPaymentMethod() : PaymentMethod.CASH);
        assignToken(appointment);
        Appointment saved = saveAndLog(appointment, "CREATED", "booked for " + Dates.display(appointment.getAppointmentDate())
                + " as " + Enums.label(appointment.getType()).toLowerCase());
        transactionService.recordAppointmentFee(saved, saved.getPaymentMethod());
        return mapper.toDto(saved);
    }

    /** What a booking for this patient (null = new patient) on this date would be: type, fee, validity, plus any open conflict. */
    @Transactional(readOnly = true)
    public AppointmentDto preview(Long patientId, LocalDate date) {
        Doctor doctor = settingsService.findClinicDoctor().orElse(null);
        Visit visit = visitFor(patientId, date == null ? LocalDate.now() : date, doctor);
        AppointmentDto dto = new AppointmentDto();
        dto.setType(visit.type());
        dto.setFee(visit.fee());
        dto.setFollowUpValidUntil(visit.validUntil());
        if (patientId != null) {
            ipdAdmissionRepository.findFirstByPatientIdAndStatusAndDeletedFalse(patientId, IpdStatus.ADMITTED)
                    .ifPresent(ipd -> {
                        dto.setActiveIpdId(ipd.getId());
                        dto.setActiveIpdCode(ipd.getIpdCode());
                    });
            repository.findFirstByPatientIdAndStatusAndDeletedFalseOrderByAppointmentDateDescIdDesc(
                            patientId, AppointmentStatus.SCHEDULED)
                    .ifPresent(open -> dto.setOpenAppointment(new AppointmentDto.OpenAppointmentDto(
                            open.getId(), open.getAppointmentCode(), open.getAppointmentDate(),
                            open.getTokenNumber(), open.getType())));
        }
        return dto;
    }

    /** Last day of free follow-up that applies to this visit (shown on the prescription). */
    public LocalDate followUpValidUntil(Appointment appointment) {
        return visitFor(appointment.getPatient().getId(), appointment.getAppointmentDate(), appointment.getDoctor()).validUntil();
    }

    // ---- status -------------------------------------------------------------------------

    @Transactional
    public AppointmentDto changeStatus(Long id, StatusChangeDto change) {
        Appointment appointment = find(id);
        appointment.setStatus(WorkflowStatus.transition(appointment.getStatus(), AppointmentStatus.class, change.status()));
        clearPriority(appointment);
        return mapper.toDto(saveAndLog(appointment, "STATUS_CHANGED", "marked " + Enums.label(appointment.getStatus()).toLowerCase()));
    }

    /** Closes a past waiting appointment when the patient never arrived (does not count as a completed visit). */
    @Transactional
    public AppointmentDto markNoShow(Long id) {
        Appointment appointment = find(id);
        if (!appointment.getAppointmentDate().isBefore(LocalDate.now())) {
            throw BusinessException.badRequest("Only past waiting appointments can be marked missed; request deletion for today's or upcoming bookings");
        }
        if (requestRepository.existsByAppointmentIdAndStatus(id, DeleteRequestStatus.PENDING)) {
            throw BusinessException.conflict("A deletion request is already pending for this appointment");
        }
        appointment.setStatus(WorkflowStatus.transition(appointment.getStatus(), AppointmentStatus.class, AppointmentStatus.NO_SHOW.name()));
        clearPriority(appointment);
        return mapper.toDto(saveAndLog(appointment, "STATUS_CHANGED", "marked missed (no-show)"));
    }

    /** Marks a waiting appointment completed (when the doctor saves the prescription). */
    public void complete(Appointment appointment) {
        appointment.setStatus(WorkflowStatus.transition(appointment.getStatus(), AppointmentStatus.class, AppointmentStatus.COMPLETED.name()));
        clearPriority(appointment);
        saveAndLog(appointment, "STATUS_CHANGED", "marked completed");
    }

    // ---- priority -----------------------------------------------------------------------

    /** Doctor asks staff to see a waiting patient earlier without altering their token number. */
    @Transactional
    public AppointmentDto requestPriority(Long id) {
        Appointment appointment = find(id);
        if (appointment.getStatus() != AppointmentStatus.SCHEDULED) {
            throw BusinessException.conflict("Only scheduled appointments can be prioritized");
        }
        if (requestRepository.existsByAppointmentIdAndStatus(id, DeleteRequestStatus.PENDING)) {
            throw BusinessException.conflict("Cannot prioritize an appointment waiting for deletion approval");
        }
        if (appointment.getPriorityStatus() != null) {
            throw BusinessException.conflict("Priority is already active for this appointment");
        }
        appointment.setPriorityStatus(PriorityStatus.REQUESTED);
        appointment.setPriorityRequestedAt(LocalDateTime.now());
        return mapper.toDto(saveAndLog(appointment, "PRIORITY_REQUESTED", "priority requested"));
    }

    /** Staff acknowledges the doctor's priority request so the patient moves to the front of waiting tokens. */
    @Transactional
    public AppointmentDto acknowledgePriority(Long id) {
        Appointment appointment = find(id);
        if (appointment.getStatus() != AppointmentStatus.SCHEDULED || appointment.getPriorityStatus() != PriorityStatus.REQUESTED) {
            throw BusinessException.conflict("No pending priority request for this appointment");
        }
        appointment.setPriorityStatus(PriorityStatus.ACKNOWLEDGED);
        return mapper.toDto(saveAndLog(appointment, "PRIORITY_ACKNOWLEDGED", "priority acknowledged"));
    }

    /** Withdraws an active priority request, returning the patient to normal token order. */
    @Transactional
    public AppointmentDto cancelPriority(Long id) {
        Appointment appointment = find(id);
        if (appointment.getPriorityStatus() == null) {
            throw BusinessException.conflict("No active priority for this appointment");
        }
        clearPriority(appointment);
        return mapper.toDto(saveAndLog(appointment, "PRIORITY_CANCELLED", "priority cancelled"));
    }

    // ---- report -------------------------------------------------------------------------

    @Transactional(readOnly = true)
    public ReportDto<AppointmentDto> report(SearchFilter filter) {
        filter.withDefaultPeriod().withDefaultSort(REPORT_SORT);
        Specification<Appointment> spec = Specs.all(Specs.notDeleted(), filterSpec(filter));
        Map<String, Map<String, Long>> breakdown = new LinkedHashMap<>();
        breakdown.put("type", reportQueries.countBy(Appointment.class, spec, "type"));
        return new ReportDto<>(reportQueries.countWithTotal(Appointment.class, spec, "status"), breakdown,
                reportQueries.countBy(Appointment.class, spec, "appointmentDate"), amounts(spec), page(filter));
    }

    // ---- delete requests ------------------------------------------------------------------

    @Transactional(readOnly = true)
    public PageResponse<DeleteRequestDto> deleteRequests(SearchFilter filter) {
        Specification<AppointmentDeleteRequest> spec = Specs.all(
                Specs.containsAny(filter.getSearch(), "appointmentCode", "patientName", "patientPhone"),
                Specs.eq("status", Enums.parse(DeleteRequestStatus.class, filter.getStatus())),
                Specs.dateTimeBetween("createdAt", filter.getFrom(), filter.getTo()));
        return crud.page(requestRepository, spec, filter.toPageable("createdAt,desc"), mapper::toDto);
    }

    /** Creates a delete request; users allowed to approve deletions remove the booking straight away. */
    @Transactional
    public DeleteRequestDto requestDelete(Long appointmentId, boolean approveNow) {
        Appointment appointment = find(appointmentId);
        ensureDeletable(appointment);
        AppointmentDeleteRequest request = saveAndLog(snapshot(appointment), "CREATED", "Deletion requested");
        return approveNow ? decide(request.getId(), DeleteRequestStatus.APPROVED.name()) : mapper.toDto(request);
    }

    /** Approve (booking permanently removed) or reject a pending request. */
    @Transactional
    public DeleteRequestDto decide(Long requestId, String requestedStatus) {
        AppointmentDeleteRequest request = crud.find(requestRepository, requestId, "Delete request");
        DeleteRequestStatus next = WorkflowStatus.transition(request.getStatus(), DeleteRequestStatus.class, requestedStatus);
        if (next == DeleteRequestStatus.APPROVED) {
            removeAppointment(request);
        }
        request.setStatus(next);
        request.setDecidedBy(CurrentUser.usernameOrSystem());
        request.setDecidedAt(LocalDateTime.now());
        return mapper.toDto(saveAndLog(request, next.name(), "Deletion " + next.name().toLowerCase()));
    }

    // ---- queue helpers ----------------------------------------------------------------------

    private Specification<Appointment> filterSpec(SearchFilter filter) {
        return Specs.all(
                Specs.containsAny(filter.getSearch(), "appointmentCode", "patient.fullName", "patient.phone", "patient.patientCode"),
                Specs.eq("status", Enums.parse(AppointmentStatus.class, filter.getStatus())),
                Specs.eq("type", Enums.parse(AppointmentType.class, filter.getType())),
                Specs.eq("patient.id", filter.getPatientId()),
                Specs.dateBetween("appointmentDate", filter.getFrom(), filter.getTo()),
                withoutPendingDelete());
    }

    /** Bookings with a pending delete request are shown only in the Requests tab, not in the queue or reports. */
    private Specification<Appointment> withoutPendingDelete() {
        return (root, query, cb) -> {
            var sub = query.subquery(Long.class);
            var request = sub.from(AppointmentDeleteRequest.class);
            sub.select(request.get("id")).where(cb.equal(request.get("appointment"), root),
                    cb.equal(request.get("status"), DeleteRequestStatus.PENDING));
            return cb.not(cb.exists(sub));
        };
    }

    private Specification<Appointment> queueOrder() {
        return (root, query, cb) -> {
            if (!Long.class.equals(query.getResultType())) {
                query.orderBy(queueOrders(root, cb));
            }
            return null;
        };
    }

    /** Scheduled (waiting) first -> admitted next -> completed last; acknowledged priority first (FIFO), then by date and original token. */
    private List<Order> queueOrders(Root<Appointment> root, CriteriaBuilder cb) {
        var scheduled = cb.equal(root.get("status"), AppointmentStatus.SCHEDULED);
        var admitted = cb.equal(root.get("status"), AppointmentStatus.ADMITTED);
        var groupOrder = cb.<Integer>selectCase()
                .when(scheduled, 0)
                .when(admitted, 1)
                .otherwise(2);
        var waitingDate = cb.<LocalDate>selectCase().when(scheduled, root.<LocalDate>get("appointmentDate"));
        var acknowledged = cb.and(scheduled, cb.equal(root.get("priorityStatus"), PriorityStatus.ACKNOWLEDGED));
        var priorityRank = cb.<Integer>selectCase().when(acknowledged, 0).otherwise(1);
        var priorityTime = cb.<LocalDateTime>selectCase().when(acknowledged, root.<LocalDateTime>get("priorityRequestedAt"));
        return List.of(
                cb.asc(groupOrder),
                cb.asc(waitingDate),
                cb.asc(priorityRank),
                cb.asc(priorityTime),
                cb.desc(root.get("appointmentDate")),
                cb.asc(root.get("tokenNumber")));
    }

    private void clearPriority(Appointment appointment) {
        appointment.setPriorityStatus(null);
        appointment.setPriorityRequestedAt(null);
    }

    private PageResponse<AppointmentDto> enrichQueue(PageResponse<AppointmentDto> page) {
        if (page.content().isEmpty()) {
            return page;
        }
        List<Long> ids = page.content().stream().map(AppointmentDto::getId).toList();
        Set<Long> pending = requestRepository.appointmentIdsWithStatus(DeleteRequestStatus.PENDING, ids);
        List<Long> patientIds = page.content().stream().map(AppointmentDto::getPatientId).distinct().toList();
        Map<Long, IpdAdmission> activeByPatient = ipdAdmissionRepository
                .findByPatientIdInAndStatusAndDeletedFalse(patientIds, IpdStatus.ADMITTED).stream()
                .collect(Collectors.toMap(ipd -> ipd.getPatient().getId(), Function.identity(), (a, b) -> a));
        page.content().forEach(dto -> {
            dto.setDeletePending(pending.contains(dto.getId()));
            IpdAdmission active = activeByPatient.get(dto.getPatientId());
            if (active != null) {
                dto.setActiveIpdId(active.getId());
                dto.setActiveIpdCode(active.getIpdCode());
            }
        });
        return page;
    }

    // ---- booking helpers ----------------------------------------------------------------------

    private void ensureNotAlreadyQueued(Appointment appointment) {
        repository.findFirstByPatientIdAndStatusAndDeletedFalseOrderByAppointmentDateDescIdDesc(
                        appointment.getPatient().getId(), AppointmentStatus.SCHEDULED)
                .ifPresent(existing -> {
                    String visitKind = existing.getType() == AppointmentType.FOLLOW_UP ? "follow-up" : "appointment";
                    if (existing.getAppointmentDate().equals(appointment.getAppointmentDate())) {
                        throw BusinessException.conflict(appointment.getPatient().getFullName()
                                + " is already in the queue for this day (token " + existing.getTokenNumber() + ")");
                    }
                    throw BusinessException.conflict(appointment.getPatient().getFullName()
                            + " already has an open waiting " + visitKind + " from "
                            + Dates.display(existing.getAppointmentDate()) + " (token " + existing.getTokenNumber()
                            + " · " + existing.getAppointmentCode() + ")");
                });
    }

    private void assignToken(Appointment appointment) {
        appointment.setAppointmentCode(codeGenerator.next(CodeType.APPOINTMENT));
        appointment.setTokenNumber(repository.maxToken(appointment.getAppointmentDate()) + 1);
        appointment.setAppointmentTime(LocalTime.now().withNano(0));
        appointment.setStatus(AppointmentStatus.SCHEDULED);
    }

    /**
     * Free follow-up when the date is within the doctor's validity days of the last completed consultation
     * (the last valid day counts), otherwise a consultation with that doctor's fee.
     */
    private Visit visitFor(Long patientId, LocalDate date, Doctor doctor) {
        int validityDays = doctor == null ? 30 : doctor.getFollowUpValidityDays();
        BigDecimal consultationFee = doctor == null || doctor.getConsultationFee() == null
                ? BigDecimal.ZERO
                : doctor.getConsultationFee();
        return repository.findFirstByPatientIdAndStatusAndTypeOrderByAppointmentDateDesc(
                        patientId, AppointmentStatus.COMPLETED, AppointmentType.CONSULTATION)
                .map(last -> last.getAppointmentDate().plusDays(validityDays))
                .filter(validUntil -> !date.isAfter(validUntil))
                .map(validUntil -> new Visit(AppointmentType.FOLLOW_UP, BigDecimal.ZERO, validUntil))
                .orElseGet(() -> new Visit(AppointmentType.CONSULTATION, consultationFee,
                        date.plusDays(validityDays)));
    }

    private void applyVisit(Appointment appointment, Visit visit) {
        appointment.setType(visit.type());
        appointment.setFee(visit.fee());
    }

    /** Informational fee totals only: completed visits and all booked visits. */
    private Map<String, BigDecimal> amounts(Specification<Appointment> spec) {
        Map<String, BigDecimal> amounts = new LinkedHashMap<>();
        amounts.put("completedFees", reportQueries.sum(Appointment.class, Specs.all(spec, Specs.eq("status", AppointmentStatus.COMPLETED)), "fee"));
        amounts.put("expectedFees", reportQueries.sum(Appointment.class, spec, "fee"));
        return amounts;
    }

    // ---- delete request helpers ----------------------------------------------------------------

    private void ensureDeletable(Appointment appointment) {
        if (appointment.getStatus() != AppointmentStatus.SCHEDULED) {
            throw BusinessException.conflict("Only scheduled appointments can be deleted");
        }
        if (requestRepository.existsByAppointmentIdAndStatus(appointment.getId(), DeleteRequestStatus.PENDING)) {
            throw BusinessException.conflict("A delete request for this appointment is already waiting for approval");
        }
    }

    private AppointmentDeleteRequest snapshot(Appointment appointment) {
        AppointmentDeleteRequest request = new AppointmentDeleteRequest();
        request.setAppointment(appointment);
        request.setAppointmentCode(appointment.getAppointmentCode());
        request.setPatientId(appointment.getPatient().getId());
        request.setPatientName(appointment.getPatient().getFullName());
        request.setPatientPhone(appointment.getPatient().getPhone());
        request.setAppointmentDate(appointment.getAppointmentDate());
        request.setTokenNumber(appointment.getTokenNumber());
        return request;
    }

    /** Permanently removes the booking of an approved request. */
    private void removeAppointment(AppointmentDeleteRequest request) {
        Appointment appointment = request.getAppointment();
        if (appointment == null || appointment.getStatus() != AppointmentStatus.SCHEDULED) {
            throw BusinessException.conflict("This appointment was already completed or removed");
        }
        request.setAppointment(null);
        transactionService.voidAppointmentTransactions(appointment,
                "Voided: appointment " + appointment.getAppointmentCode() + " deleted");
        activityService.log(TYPE, appointment.getId(), appointment.getPatient().getId(), "DELETED",
                label(appointment) + " deleted, approved by " + CurrentUser.usernameOrSystem());
        repository.delete(appointment);
        repository.flush();
    }

    // ---- timeline ---------------------------------------------------------------------------------

    private Appointment saveAndLog(Appointment appointment, String action, String description) {
        Appointment saved = crud.save(repository, appointment);
        activityService.log(TYPE, saved.getId(), saved.getPatient().getId(), action, label(saved) + " " + description);
        return saved;
    }

    private AppointmentDeleteRequest saveAndLog(AppointmentDeleteRequest request, String action, String description) {
        AppointmentDeleteRequest saved = crud.save(requestRepository, request);
        activityService.log(REQUEST_TYPE, saved.getId(), saved.getPatientId(), action, description + " for appointment "
                + saved.getAppointmentCode() + " (token " + saved.getTokenNumber() + ")");
        return saved;
    }

    private String label(Appointment appointment) {
        return "Appointment " + appointment.getAppointmentCode() + " (token " + appointment.getTokenNumber() + ")";
    }

    private record Visit(AppointmentType type, BigDecimal fee, LocalDate validUntil) {
    }
}
