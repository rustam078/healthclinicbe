package com.clinic.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import lombok.Getter;
import lombok.Setter;

/** Batch generator for hospital building floors (e.g. 3 floors starting from Ground Floor 0 -> 0, 1, 2). */
@Getter
@Setter
public class BuildingFloorsRequest {

    @NotNull(message = "Total floors is required")
    @Min(value = 1, message = "Building must have at least 1 floor")
    @Max(value = 50, message = "At most 50 floors can be generated at once")
    private Integer totalFloors;

    private Boolean includeGroundFloor = Boolean.TRUE;
}
