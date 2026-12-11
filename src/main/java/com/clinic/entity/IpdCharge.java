package com.clinic.entity;

import com.clinic.enums.ChargeBillingUnit;
import com.clinic.enums.ChargeCategory;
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
import java.time.LocalDate;

/** Itemized IPD service, lab test, medication, or extra charge recorded against an admission. */
@Getter
@Setter
@Entity
@Table(name = "ipd_charges")
public class IpdCharge extends BaseEntity {

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "admission_id")
    private IpdAdmission admission;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "service_item_id")
    private IpdServiceItem serviceItem;

    private LocalDate chargeDate;
    private String description;

    @Enumerated(EnumType.STRING)
    private ChargeCategory category = ChargeCategory.SERVICE;

    @Enumerated(EnumType.STRING)
    private ChargeBillingUnit billingUnit = ChargeBillingUnit.FIXED;

    private BigDecimal quantity = BigDecimal.ONE;
    private BigDecimal unitPrice = BigDecimal.ZERO;
    private BigDecimal totalAmount = BigDecimal.ZERO;
    private String notes;
}
