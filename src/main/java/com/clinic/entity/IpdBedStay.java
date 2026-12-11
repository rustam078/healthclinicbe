package com.clinic.entity;

import com.clinic.enums.RoomType;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/** One continuous bed/room occupancy segment within an IPD admission, capturing the room rate at assignment time. */
@Getter
@Setter
@Entity
@Table(name = "ipd_bed_stays")
public class IpdBedStay extends BaseEntity {

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "admission_id")
    private IpdAdmission admission;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "bed_id")
    private Bed bed;

    private String roomNumber;

    @Enumerated(EnumType.STRING)
    private RoomType roomType;

    private String bedNumber;
    private BigDecimal dailyRate;
    private LocalDateTime startedAt;
    private LocalDateTime endedAt;
    private String transferNote;

    public static IpdBedStay start(IpdAdmission admission, Bed bed, LocalDateTime startedAt, String transferNote) {
        IpdBedStay stay = new IpdBedStay();
        stay.setAdmission(admission);
        stay.setBed(bed);
        stay.setRoomNumber(bed.getRoom().getRoomNumber());
        stay.setRoomType(bed.getRoom().getRoomType());
        stay.setBedNumber(bed.getBedNumber());
        stay.setDailyRate(bed.getRoom().getDailyCharge());
        stay.setStartedAt(startedAt);
        stay.setTransferNote(transferNote);
        return stay;
    }
}
