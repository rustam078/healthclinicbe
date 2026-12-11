package com.clinic.dto;

import com.clinic.dto.ValidationGroups.OnCreate;
import com.clinic.entity.Appointment;
import com.clinic.enums.Access;
import com.clinic.enums.AppointmentStatus;
import com.clinic.enums.AppointmentType;
import com.clinic.enums.Gender;
import com.clinic.enums.PaymentMethod;
import com.clinic.enums.PriorityStatus;

import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.FutureOrPresent;
import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;

/**
 * Booking request and appointment view. To book, send either {@code patientId} (existing patient, optionally
 * with corrected {@code patient} details) or only {@code patient} (a new patient). Everything else is decided
 * by the server: token, visit type, fee, doctor and status.
 */
@Getter
@Setter
public class AppointmentDto extends AuditedDto {

    @JsonProperty(access = JsonProperty.Access.READ_ONLY)
    private String appointmentCode;

    @JsonProperty(access = JsonProperty.Access.READ_ONLY)
    private Integer tokenNumber;

    private Long patientId;

    @Valid
    @JsonProperty(access = JsonProperty.Access.WRITE_ONLY)
    private PatientDto patient;

    /** Defaults to today. */
    @FutureOrPresent(groups = OnCreate.class, message = "Appointment date cannot be in the past")
    private LocalDate appointmentDate;

    @DecimalMin(value = "0.1", message = "Weight must be at least 0.1 kg")
    @DecimalMax(value = "500.0", message = "Weight must be at most 500 kg")
    @Digits(integer = 3, fraction = 2, message = "Weight can have at most 2 decimal places")
    private BigDecimal weightKg;

    @DecimalMin(value = "80.0", message = "Temperature must be at least 80.0 °F")
    @DecimalMax(value = "115.0", message = "Temperature must be at most 115.0 °F")
    @Digits(integer = 3, fraction = 1, message = "Temperature can have at most 1 decimal place")
    private BigDecimal temperatureF;

    @JsonProperty(access = JsonProperty.Access.READ_ONLY)
    private LocalTime appointmentTime;

    @JsonProperty(access = JsonProperty.Access.READ_ONLY)
    private AppointmentType type;

    @JsonProperty(access = JsonProperty.Access.READ_ONLY)
    private AppointmentStatus status;

    @JsonProperty(access = JsonProperty.Access.READ_ONLY)
    private BigDecimal fee;

    private PaymentMethod paymentMethod;

    /** Last day a free follow-up is possible (set on booking previews). */
    @JsonProperty(access = JsonProperty.Access.READ_ONLY)
    private LocalDate followUpValidUntil;

    /** True while a delete request for this appointment is waiting for approval. */
    @JsonProperty(access = JsonProperty.Access.READ_ONLY)
    private boolean deletePending;

    @JsonProperty(access = JsonProperty.Access.READ_ONLY)
    private PriorityStatus priorityStatus;

    @JsonProperty(access = JsonProperty.Access.READ_ONLY)
    private LocalDateTime priorityRequestedAt;

    @JsonProperty(access = JsonProperty.Access.READ_ONLY)
    private String patientName;

    @JsonProperty(access = JsonProperty.Access.READ_ONLY)
    private String patientCode;

    @JsonProperty(access = JsonProperty.Access.READ_ONLY)
    private String patientPhone;

    @JsonProperty(access = JsonProperty.Access.READ_ONLY)
    private Gender patientGender;

    @JsonProperty(access = JsonProperty.Access.READ_ONLY)
    private LocalDate patientDateOfBirth;

    @JsonProperty(access = JsonProperty.Access.READ_ONLY)
    private String patientAgeText;

    @JsonProperty(access = JsonProperty.Access.READ_ONLY)
    private String patientAddress;

    @JsonProperty(access = JsonProperty.Access.READ_ONLY)
    private String patientEmergencyContactName;

    @JsonProperty(access = JsonProperty.Access.READ_ONLY)
    private boolean patientDeleted;

    @JsonProperty(access = JsonProperty.Access.READ_ONLY)
    private String doctorName;

    @JsonProperty(access = JsonProperty.Access.READ_ONLY)
    private Long activeIpdId;

    @JsonProperty(access = JsonProperty.Access.READ_ONLY)
    private String activeIpdCode;

    /** Set on booking previews when the patient already has a waiting appointment on any date. */
    @JsonProperty(access = JsonProperty.Access.READ_ONLY)
    private OpenAppointmentDto openAppointment;

    public record OpenAppointmentDto(
            Long id,
            String appointmentCode,
            LocalDate appointmentDate,
            Integer tokenNumber,
            AppointmentType type) {
    }
}
