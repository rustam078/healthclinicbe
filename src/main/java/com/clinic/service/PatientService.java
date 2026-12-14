package com.clinic.service;

import com.clinic.dto.PageResponse;
import com.clinic.dto.PatientDto;
import com.clinic.dto.SearchFilter;
import com.clinic.entity.IpdAdmission;
import com.clinic.entity.Patient;
import com.clinic.enums.AppointmentStatus;
import com.clinic.enums.IpdStatus;
import com.clinic.enums.PatientStatus;
import com.clinic.enums.WalkInStatus;
import com.clinic.exception.BusinessException;
import com.clinic.mapper.PatientMapper;
import com.clinic.repository.AppointmentRepository;
import com.clinic.repository.IpdAdmissionRepository;
import com.clinic.repository.PatientRepository;
import com.clinic.repository.Specs;
import com.clinic.repository.WalkInRequestRepository;
import com.clinic.util.CodeGenerator;
import com.clinic.util.CodeGenerator.CodeType;
import com.clinic.util.Enums;

import lombok.RequiredArgsConstructor;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Objects;

/** Patient module: the central patient record. */
@Service
@RequiredArgsConstructor
public class PatientService {

    private static final String TYPE = "PATIENT";
    private static final List<WalkInStatus> ACTIVE_WALK_IN = List.of(
            WalkInStatus.PENDING, WalkInStatus.ACCEPTED, WalkInStatus.CHECKED_IN, WalkInStatus.DEFERRED);

    private final PatientRepository repository;
    private final IpdAdmissionRepository admissionRepository;
    private final AppointmentRepository appointmentRepository;
    private final WalkInRequestRepository walkInRepository;
    private final PatientMapper mapper;
    private final CrudSupport crud;
    private final CodeGenerator codeGenerator;
    private final ActivityService activityService;

    @Transactional(readOnly = true)
    public PageResponse<PatientDto> page(SearchFilter filter) {
        return crud.page(repository, filterSpec(filter), filter.toPageable("createdAt,desc"), mapper::toDto);
    }

    @Transactional(readOnly = true)
    public PatientDto get(Long id) {
        return mapper.toDto(find(id));
    }

    @Transactional
    public PatientDto create(PatientDto dto) {
        return mapper.toDto(register(dto));
    }

    @Transactional
    public PatientDto update(Long id, PatientDto dto) {
        Patient patient = find(id);
        mapper.updateEntity(dto, patient);
        prepare(patient);
        return mapper.toDto(saveAndLog(patient, "UPDATED", "Patient details updated"));
    }

    @Transactional
    public void delete(Long id) {
        Patient patient = find(id);
        if (admissionRepository.existsByPatientIdAndStatusAndDeletedFalse(id, IpdStatus.ADMITTED)) {
            throw BusinessException.conflict("This patient is currently admitted and cannot be deleted");
        }
        if (appointmentRepository.existsByPatientIdAndStatusAndDeletedFalse(id, AppointmentStatus.SCHEDULED)) {
            throw BusinessException.conflict("This patient has scheduled appointments and cannot be deleted");
        }
        if (walkInRepository.existsByPatientIdAndStatusInAndDeletedFalse(id, ACTIVE_WALK_IN)) {
            throw BusinessException.conflict("This patient has an active walk-in visit and cannot be deleted");
        }
        patient.setDeleted(true);
        saveAndLog(patient, "DELETED", "Patient record deleted");
    }

    public Patient find(Long id) {
        return crud.find(repository, id, "Patient");
    }

    /**
     * Patient for a new appointment: registers a new patient, or uses the selected existing patient.
     * Existing non-blank details can only be edited from Patients; missing/blank fields may be filled while booking.
     */
    @Transactional
    public Patient forBooking(Long patientId, PatientDto details) {
        if (patientId == null) {
            requireBookingContact(requireDetails(details));
            return register(details);
        }
        Patient patient = find(patientId);
        if (details != null) {
            fillMissingBookingDetails(patient, details);
        }
        requireBookingContact(patient.getEmergencyContactName(), patient.getAddress());
        return patient;
    }

    // ---- helpers ------------------------------------------------------------------

    private Patient register(PatientDto dto) {
        Patient patient = mapper.toEntity(dto);
        patient.setPatientCode(codeGenerator.next(CodeType.PATIENT));
        prepare(patient);
        return saveAndLog(patient, "CREATED", "Patient registered (" + patient.getPatientCode() + ")");
    }

    private Specification<Patient> filterSpec(SearchFilter filter) {
        return Specs.all(
                Specs.containsAny(filter.getSearch(), "fullName", "phone", "patientCode"),
                Specs.eq("status", Enums.parse(PatientStatus.class, filter.getStatus())),
                Specs.dateTimeBetween("createdAt", filter.getFrom(), filter.getTo()),
                filter.isNotAdmitted() ? notAdmitted() : null);
    }

    private Specification<Patient> notAdmitted() {
        return (root, query, cb) -> {
            var sub = query.subquery(Long.class);
            var admission = sub.from(IpdAdmission.class);
            sub.select(admission.get("id")).where(cb.equal(admission.get("patient"), root),
                    cb.equal(admission.get("status"), IpdStatus.ADMITTED), cb.isFalse(admission.get("deleted")));
            return cb.not(cb.exists(sub));
        };
    }

    private void prepare(Patient patient) {
        if (patient.getStatus() == null) {
            patient.setStatus(PatientStatus.ACTIVE);
        }
        ensureNotDuplicate(patient);
    }

    /** Name + mobile number must be unique (a family may share one number). */
    private void ensureNotDuplicate(Patient patient) {
        Long ownId = patient.getId() == null ? -1L : patient.getId();
        if (repository.existsByPhoneAndFullNameIgnoreCaseAndDeletedFalseAndIdNot(patient.getPhone(), patient.getFullName(), ownId)) {
            throw BusinessException.conflict("A patient named " + patient.getFullName()
                    + " is already registered with this mobile number. Select them from the list instead");
        }
    }

    private PatientDto requireDetails(PatientDto details) {
        if (details == null) {
            throw BusinessException.badRequest("Enter the patient's details or select an existing patient");
        }
        return details;
    }

    private void requireBookingContact(PatientDto details) {
        requireBookingContact(details.getEmergencyContactName(), details.getAddress());
    }

    private void requireBookingContact(String parentName, String address) {
        if (parentName == null || parentName.isBlank()) {
            throw BusinessException.badRequest("Parent name is required");
        }
        if (address == null || address.isBlank()) {
            throw BusinessException.badRequest("Address is required");
        }
        if (address.trim().length() > 50) {
            throw BusinessException.badRequest("Address must be at most 50 characters");
        }
    }

    private boolean isBlankText(String value) {
        return value == null || value.isBlank();
    }

    private boolean sameText(String existing, String incoming) {
        return Objects.equals(existing == null ? null : existing.trim(), incoming == null ? null : incoming.trim());
    }

    private void rejectIfChanged(boolean differs) {
        if (differs) {
            throw BusinessException.badRequest("Existing patient details cannot be edited from appointment booking. Update them in Patients instead");
        }
    }

    private void fillMissingBookingDetails(Patient patient, PatientDto details) {
        boolean updated = false;
        if (isBlankText(patient.getFullName())) {
            if (!isBlankText(details.getFullName())) {
                patient.setFullName(details.getFullName().trim());
                updated = true;
            }
        } else {
            rejectIfChanged(!sameText(patient.getFullName(), details.getFullName()));
        }

        if (isBlankText(patient.getPhone())) {
            if (!isBlankText(details.getPhone())) {
                patient.setPhone(details.getPhone().trim());
                updated = true;
            }
        } else {
            rejectIfChanged(details.getPhone() != null && !sameText(patient.getPhone(), details.getPhone()));
        }

        if (patient.getGender() == null) {
            if (details.getGender() != null) {
                patient.setGender(details.getGender());
                updated = true;
            }
        } else {
            rejectIfChanged(details.getGender() != null && patient.getGender() != details.getGender());
        }

        if (patient.getDateOfBirth() == null) {
            if (details.getDateOfBirth() != null) {
                patient.setDateOfBirth(details.getDateOfBirth());
                updated = true;
            }
        } else {
            rejectIfChanged(!Objects.equals(patient.getDateOfBirth(), details.getDateOfBirth()));
        }

        if (isBlankText(patient.getEmergencyContactName())) {
            if (!isBlankText(details.getEmergencyContactName())) {
                patient.setEmergencyContactName(details.getEmergencyContactName().trim());
                updated = true;
            }
        } else {
            rejectIfChanged(!sameText(patient.getEmergencyContactName(), details.getEmergencyContactName()));
        }

        if (isBlankText(patient.getAddress())) {
            if (!isBlankText(details.getAddress())) {
                patient.setAddress(details.getAddress().trim());
                updated = true;
            }
        } else {
            rejectIfChanged(!sameText(patient.getAddress(), details.getAddress()));
        }

        if (updated) {
            ensureNotDuplicate(patient);
            saveAndLog(patient, "UPDATED", "Missing patient details filled while booking an appointment");
        }
    }

    private Patient saveAndLog(Patient patient, String action, String description) {
        Patient saved = crud.save(repository, patient);
        activityService.log(TYPE, saved.getId(), saved.getId(), action, description);
        return saved;
    }
}
