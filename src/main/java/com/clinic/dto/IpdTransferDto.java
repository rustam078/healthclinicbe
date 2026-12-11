package com.clinic.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;

@Getter
@Setter
public class IpdTransferDto {

    @NotNull(message = "Target bed is required")
    private Long bedId;

    @NotNull(message = "Transfer date and time is required")
    private LocalDateTime transferredAt;

    @Size(max = 500, message = "Transfer note must be at most 500 characters")
    private String note;
}
