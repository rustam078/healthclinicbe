package com.clinic.entity;

import com.clinic.enums.ChargeBillingUnit;
import com.clinic.enums.ChargeCategory;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;

/** Master catalog item for reusable IPD services (e.g., Oxygen per hour, Ventilator per day). */
@Getter
@Setter
@Entity
@Table(name = "ipd_service_items")
public class IpdServiceItem extends BaseEntity {

    private String name;

    @Enumerated(EnumType.STRING)
    private ChargeCategory category = ChargeCategory.SERVICE;

    @Enumerated(EnumType.STRING)
    private ChargeBillingUnit billingUnit = ChargeBillingUnit.PER_HOUR;

    private BigDecimal unitPrice = BigDecimal.ZERO;
    private boolean active = true;
}
