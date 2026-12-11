package com.clinic.dto;

import com.clinic.enums.AppointmentStatus;
import com.clinic.enums.AppointmentType;
import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

@Getter
@Setter
public class PastPrescriptionDto {
    private Long appointmentId;
    private String appointmentCode;
    private Integer tokenNumber;
    private LocalDate appointmentDate;
    private AppointmentType type;
    private AppointmentStatus status;
    private BigDecimal weightKg;
    private BigDecimal temperatureF;
    private String strokes;
    private String weightStrokes;
    private LocalDate followUpDate;
    private LocalDate validUntil;
    private LocalDateTime completedAt;
    private LocalDateTime updatedAt;
    private String patientName;
    private String patientCode;
    private String patientPhone;
    private String patientGender;
    private String patientAgeText;
    private String patientAddress;
    private boolean hasContent;
}
