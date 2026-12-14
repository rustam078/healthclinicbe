package com.clinic.dto;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;

@Getter
@Setter
public class RoomTypeDto extends AuditedDto {

    @NotBlank(message = "Room type name is required")
    @Size(max = 60, message = "Room type name must be at most 60 characters")
    private String name;

    @NotNull(message = "Default daily charge is required (use 0 if none)")
    @PositiveOrZero(message = "Default daily charge cannot be negative")
    @DecimalMax(value = "99999999.99", message = "Default daily charge is too large")
    private BigDecimal defaultDailyCharge;

    @Size(max = 160, message = "Description must be at most 160 characters")
    private String description;

    private Boolean active;
}
