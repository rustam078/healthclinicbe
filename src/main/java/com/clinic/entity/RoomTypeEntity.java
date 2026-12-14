package com.clinic.entity;

import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;

/** Customizable hospital room / ward category (e.g. General, ICU, NICU, Deluxe). */
@Getter
@Setter
@Entity
@Table(name = "room_types")
public class RoomTypeEntity extends BaseEntity {

    private String name;
    private BigDecimal defaultDailyCharge = BigDecimal.ZERO;
    private String description;
    private boolean active = true;
}
