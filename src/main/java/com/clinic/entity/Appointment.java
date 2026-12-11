package com.clinic.entity;

import com.clinic.enums.AppointmentStatus;
import com.clinic.enums.AppointmentType;
import com.clinic.enums.PaymentMethod;
import com.clinic.enums.PriorityStatus;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;

/** One visit in the day's queue. Patients are seen in token order (first come, first served). */
@Getter
@Setter
@Entity
@Table(name = "appointments")
public class Appointment extends BaseEntity {

    @Column(updatable = false)
    private String appointmentCode;

    @Column(updatable = false)
    private Integer tokenNumber;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "patient_id")
    private Patient patient;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "doctor_id")
    private Doctor doctor;

    private LocalDate appointmentDate;

    /** Time the booking was made (arrival order is kept by the token number). */
    private LocalTime appointmentTime;

    @Enumerated(EnumType.STRING)
    private AppointmentType type;

    @Enumerated(EnumType.STRING)
    private AppointmentStatus status = AppointmentStatus.SCHEDULED;

    private BigDecimal fee;

    @Enumerated(EnumType.STRING)
    private PaymentMethod paymentMethod = PaymentMethod.CASH;

    @Column(name = "weight_kg", precision = 5, scale = 2)
    private BigDecimal weightKg;

    @Column(name = "temperature_f", precision = 4, scale = 1)
    private BigDecimal temperatureF;

    @Enumerated(EnumType.STRING)
    private PriorityStatus priorityStatus;

    private LocalDateTime priorityRequestedAt;

    @Version
    private Long version;
}
