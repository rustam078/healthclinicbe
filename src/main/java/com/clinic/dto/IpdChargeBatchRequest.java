package com.clinic.dto;

import com.clinic.enums.ChargeBillingUnit;
import com.clinic.enums.ChargeCategory;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

@Getter
@Setter
public class IpdChargeBatchRequest {

    @NotNull(message = "Date is required")
    private LocalDate chargeDate;

    @NotEmpty(message = "Add at least one service, test, or charge")
    @Valid
    private List<Item> items;

    @Getter
    @Setter
    public static class Item {

        private Long serviceItemId;

        @Size(max = 160, message = "Description must be at most 160 characters")
        private String description;

        private ChargeCategory category;
        private ChargeBillingUnit billingUnit;

        @DecimalMin(value = "0.01", message = "Quantity must be greater than zero")
        private BigDecimal quantity = BigDecimal.ONE;

        @DecimalMin(value = "0.0", message = "Price cannot be negative")
        private BigDecimal unitPrice;

        @Size(max = 500, message = "Notes must be at most 500 characters")
        private String notes;
    }
}
