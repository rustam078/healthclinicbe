package com.clinic.entity;

import com.clinic.enums.WalkInResponseType;
import com.clinic.enums.WalkInStatus;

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

import java.time.LocalDate;
import java.time.LocalDateTime;

/** Unregistered guest or visitor asking to see the doctor without a token appointment. */
@Getter
@Setter
@Entity
@Table(name = "walk_in_requests")
public class WalkInRequest extends BaseEntity {

    @Column(updatable = false)
    private String requestCode;

    private String guestName;
    private String guestPhone;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "patient_id")
    private Patient patient;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "doctor_id")
    private Doctor doctor;

    private LocalDate visitDate;
    private String purpose;

    @Enumerated(EnumType.STRING)
    private WalkInStatus status = WalkInStatus.PENDING;

    @Enumerated(EnumType.STRING)
    private WalkInResponseType responseType;

    private Integer estimatedWaitMinutes;
    private LocalDate expectedDate;
    private LocalDateTime expectedAt;
    private LocalDateTime acceptedAt;
    private LocalDateTime checkedInAt;
    private LocalDateTime completedAt;
    private String doctorNote;

    @Version
    private Long version;
}
