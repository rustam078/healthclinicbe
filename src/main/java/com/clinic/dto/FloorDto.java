package com.clinic.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class FloorDto extends AuditedDto {

    @NotNull(message = "Floor number is required")
    @Min(value = -10, message = "Floor number must be at least -10")
    @Max(value = 200, message = "Floor number cannot exceed 200")
    private Integer floorNumber;

    @NotBlank(message = "Floor name is required")
    @Size(max = 60, message = "Floor name must be at most 60 characters")
    private String name;

    @Size(max = 160, message = "Notes must be at most 160 characters")
    private String notes;

    private Boolean active;

    @JsonProperty(access = JsonProperty.Access.READ_ONLY)
    private Long roomCount;

    @JsonProperty(access = JsonProperty.Access.READ_ONLY)
    private Long bedCount;
}
