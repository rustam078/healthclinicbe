package com.clinic.dto;

import com.clinic.enums.ChargeBillingUnit;
import com.clinic.enums.ChargeCategory;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;

@Getter
@Setter
public class IpdServiceItemDto extends AuditedDto {

    @NotBlank(message = "Service name is required")
    @Size(max = 120, message = "Service name must be at most 120 characters")
    private String name;

    @NotNull(message = "Category is required")
    private ChargeCategory category = ChargeCategory.SERVICE;

    @NotNull(message = "Billing unit is required")
    private ChargeBillingUnit billingUnit = ChargeBillingUnit.PER_HOUR;

    @NotNull(message = "Rate is required")
    @DecimalMin(value = "0.0", message = "Rate cannot be negative")
    private BigDecimal unitPrice;

    private Boolean active = Boolean.TRUE;
}
