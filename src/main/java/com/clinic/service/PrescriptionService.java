package com.clinic.service;

import com.clinic.dto.PastPrescriptionDto;
import com.clinic.dto.PrescriptionDto;
import com.clinic.entity.Appointment;
import com.clinic.entity.Patient;
import com.clinic.entity.Prescription;
import com.clinic.enums.AppointmentStatus;
import com.clinic.exception.BusinessException;
import com.clinic.repository.AppointmentRepository;
import com.clinic.repository.PrescriptionRepository;
import com.clinic.util.Dates;

import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * The doctor's handwritten prescription. Writing it and pressing "Save & complete" completes the appointment.
 * Once completed, only an administrator may change it; everyone else can view and print.
 */
@Service
@RequiredArgsConstructor
public class PrescriptionService {

    private final PrescriptionRepository repository;
    private final AppointmentRepository appointmentRepository;
    private final AppointmentService appointmentService;
    private final ActivityService activityService;

    @Transactional(readOnly = true)
    public PrescriptionDto get(Long appointmentId, boolean canWrite, boolean admin) {
        Appointment appointment = appointmentService.find(appointmentId);
        Prescription prescription = repository.findByAppointmentId(appointmentId).orElseGet(() -> blank(appointment));
        boolean editable = canWrite && appointment.getStatus() != AppointmentStatus.NO_SHOW
                && (admin || appointment.getStatus() != AppointmentStatus.COMPLETED);
        return toDto(prescription, editable);
    }

    @Transactional(readOnly = true)
    public List<PastPrescriptionDto> history(Long appointmentId) {
        Appointment current = appointmentService.find(appointmentId);
        List<Appointment> prior = appointmentRepository
                .findByPatientIdAndIdNotAndStatusInAndDeletedFalseOrderByAppointmentDateDescTokenNumberDesc(
                        current.getPatient().getId(),
                        appointmentId,
                        List.of(AppointmentStatus.COMPLETED, AppointmentStatus.ADMITTED),
                        PageRequest.of(0, 20));
        if (prior.isEmpty()) {
            return List.of();
        }
        List<Long> ids = prior.stream().map(Appointment::getId).toList();
        Map<Long, Prescription> byAppt = repository.findByAppointmentIdIn(ids).stream()
                .collect(Collectors.toMap(rx -> rx.getAppointment().getId(), Function.identity(), (a, b) -> a));
        return prior.stream()
                .map(appt -> toPastDto(appt, byAppt.get(appt.getId())))
                .filter(PastPrescriptionDto::isHasContent)
                .toList();
    }

    /** Auto-save while writing (does not complete the appointment). */
    @Transactional
    public PrescriptionDto save(Long appointmentId, PrescriptionDto dto, boolean admin) {
        Prescription prescription = writable(appointmentId, admin);
        apply(prescription, dto);
        return toDto(repository.save(prescription), true);
    }

    /** Saves the prescription and marks the appointment completed (first time only). */
    @Transactional
    public PrescriptionDto complete(Long appointmentId, PrescriptionDto dto, boolean admin) {
        Prescription prescription = writable(appointmentId, admin);
        apply(prescription, dto);
        boolean firstTime = prescription.getCompletedAt() == null;
        if (firstTime) {
            prescription.setCompletedAt(LocalDateTime.now());
            appointmentService.complete(prescription.getAppointment());
        }
        log(prescription, firstTime ? "Prescription written" : "Prescription updated");
        return toDto(repository.save(prescription), admin);
    }

    private Prescription writable(Long appointmentId, boolean admin) {
        Appointment appointment = appointmentService.find(appointmentId);
        if (appointment.getStatus() == AppointmentStatus.NO_SHOW) {
            throw BusinessException.conflict("Cannot write a prescription for a missed appointment");
        }
        if (appointment.getStatus() == AppointmentStatus.COMPLETED && !admin) {
            throw BusinessException.forbidden("Only an administrator can change the prescription of a completed appointment");
        }
        return repository.findByAppointmentId(appointmentId).orElseGet(() -> blank(appointment));
    }

    private void apply(Prescription prescription, PrescriptionDto dto) {
        validate(dto, prescription.getAppointment());
        prescription.setStrokes(dto.getStrokes());
        prescription.setWeightStrokes(dto.getWeightStrokes() == null ? "[]" : dto.getWeightStrokes());
        prescription.setFollowUpDate(dto.getFollowUpDate());
    }

    private Prescription blank(Appointment appointment) {
        Prescription prescription = new Prescription();
        prescription.setAppointment(appointment);
        prescription.setPatientId(appointment.getPatient().getId());
        return prescription;
    }

    private void log(Prescription prescription, String description) {
        Appointment appointment = prescription.getAppointment();
        activityService.log("APPOINTMENT", appointment.getId(), prescription.getPatientId(), "UPDATED",
                description + " for appointment " + appointment.getAppointmentCode());
    }

    private PrescriptionDto toDto(Prescription prescription, boolean editable) {
        PrescriptionDto dto = new PrescriptionDto();
        dto.setId(prescription.getId());
        dto.setAppointmentId(prescription.getAppointment().getId());
        dto.setStrokes(prescription.getStrokes());
        dto.setWeightStrokes(prescription.getWeightStrokes());
        dto.setFollowUpDate(prescription.getFollowUpDate());
        dto.setCompletedAt(prescription.getCompletedAt());
        dto.setEditable(editable);
        return withMeta(dto, prescription);
    }

    private PrescriptionDto withMeta(PrescriptionDto dto, Prescription prescription) {
        dto.setUpdatedAt(prescription.getUpdatedAt());
        dto.setUpdatedBy(prescription.getUpdatedBy());
        dto.setValidUntil(appointmentService.followUpValidUntil(prescription.getAppointment()));
        return dto;
    }

    private void validate(PrescriptionDto dto, Appointment appointment) {
        if (!dto.getStrokes().stripLeading().startsWith("[")) {
            throw BusinessException.badRequest("Invalid prescription content");
        }
        if (dto.getFollowUpDate() != null && dto.getFollowUpDate().isBefore(appointment.getAppointmentDate())) {
            throw BusinessException.badRequest("Follow-up date cannot be before the visit date");
        }
    }

    private PastPrescriptionDto toPastDto(Appointment appt, Prescription rx) {
        PastPrescriptionDto dto = new PastPrescriptionDto();
        dto.setAppointmentId(appt.getId());
        dto.setAppointmentCode(appt.getAppointmentCode());
        dto.setTokenNumber(appt.getTokenNumber());
        dto.setAppointmentDate(appt.getAppointmentDate());
        dto.setType(appt.getType());
        dto.setStatus(appt.getStatus());
        dto.setWeightKg(appt.getWeightKg());
        dto.setTemperatureF(appt.getTemperatureF());
        Patient patient = appt.getPatient();
        dto.setPatientName(patient.getFullName());
        dto.setPatientCode(patient.getPatientCode());
        dto.setPatientPhone(patient.getPhone());
        dto.setPatientGender(patient.getGender() == null ? null : patient.getGender().name());
        dto.setPatientAgeText(Dates.ageText(patient.getDateOfBirth()));
        dto.setPatientAddress(patient.getAddress());

        String strokes = rx == null || rx.getStrokes() == null ? "[]" : rx.getStrokes();
        String weightStrokes = rx == null || rx.getWeightStrokes() == null ? "[]" : rx.getWeightStrokes();
        dto.setStrokes(strokes);
        dto.setWeightStrokes(weightStrokes);
        if (rx != null) {
            dto.setFollowUpDate(rx.getFollowUpDate());
            dto.setCompletedAt(rx.getCompletedAt());
            dto.setUpdatedAt(rx.getUpdatedAt());
        }
        dto.setValidUntil(appointmentService.followUpValidUntil(appt));
        boolean hasInk = hasStrokes(strokes) || hasStrokes(weightStrokes);
        dto.setHasContent(rx != null && (hasInk || rx.getFollowUpDate() != null));
        return dto;
    }

    private static boolean hasStrokes(String json) {
        if (json == null) {
            return false;
        }
        String trimmed = json.trim();
        return trimmed.startsWith("[") && trimmed.length() > 2;
    }
}
