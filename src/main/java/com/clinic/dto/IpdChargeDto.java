package com.clinic.dto;

import com.clinic.enums.ChargeBillingUnit;
import com.clinic.enums.ChargeCategory;
import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.LocalDate;

@Getter
@Setter
public class IpdChargeDto extends AuditedDto {

    private Long admissionId;
    private Long serviceItemId;
    private LocalDate chargeDate;
    private String description;
    private ChargeCategory category;
    private ChargeBillingUnit billingUnit;
    private BigDecimal quantity;
    private BigDecimal unitPrice;
    private BigDecimal totalAmount;
    private String notes;
}
