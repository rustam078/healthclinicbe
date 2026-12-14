package com.clinic.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;
import java.util.List;

/** Batch room + bed creator for a floor (each room can have its own type, bed count, and daily price). */
@Getter
@Setter
public class FloorRoomsBatchRequest {

    @NotEmpty(message = "Add at least one room")
    @Valid
    private List<RoomInput> rooms;

    @Getter
    @Setter
    public static class RoomInput {

        @NotBlank(message = "Room number is required")
        @Size(max = 30, message = "Room number must be at most 30 characters")
        private String roomNumber;

        @NotNull(message = "Room type is required")
        private Long roomTypeId;

        @NotNull(message = "Daily charge is required (use 0 if none)")
        @PositiveOrZero(message = "Daily charge cannot be negative")
        @DecimalMax(value = "99999999.99", message = "Daily charge is too large")
        private BigDecimal dailyCharge;

        @NotNull(message = "Number of beds is required")
        @Min(value = 0, message = "Beds cannot be negative")
        @Max(value = 50, message = "At most 50 beds per room can be added at once")
        private Integer bedCount = 1;

        private Boolean active = Boolean.TRUE;
    }
}
