package com.clinic.dto;

import com.clinic.enums.WalkInResponseType;
import com.clinic.enums.WalkInStatus;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDate;
import java.time.LocalTime;

/** Doctor's response to a guest / walk-in visit request. */
@Getter
@Setter
public class WalkInResponseDto {

    @NotNull(message = "Response status is required")
    private WalkInStatus status;

    private WalkInResponseType responseType;

    @Min(value = 0, message = "Wait time cannot be negative")
    @Max(value = 480, message = "Wait time must be at most 480 minutes")
    private Integer estimatedWaitMinutes;

    private LocalDate expectedDate;

    private LocalTime expectedTime;

    @Size(max = 500, message = "Note must be at most 500 characters")
    private String doctorNote;
}
