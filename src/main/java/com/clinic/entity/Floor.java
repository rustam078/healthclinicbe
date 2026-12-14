package com.clinic.entity;

import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

/** Building floor containing rooms and beds (0 = Ground Floor, 1 = 1st Floor, etc.). */
@Getter
@Setter
@Entity
@Table(name = "floors")
public class Floor extends BaseEntity {

    private Integer floorNumber;
    private String name;
    private String notes;
    private boolean active = true;
}
