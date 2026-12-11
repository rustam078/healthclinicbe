package com.clinic.dto;

import com.clinic.dto.ValidationGroups.OnCreate;
import com.clinic.enums.WalkInResponseType;
import com.clinic.enums.WalkInStatus;

import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.constraints.FutureOrPresent;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDate;
import java.time.LocalDateTime;

/** Guest / walk-in visit request and view. Does not require a registered patient record. */
@Getter
@Setter
public class WalkInRequestDto extends AuditedDto {

    @JsonProperty(access = JsonProperty.Access.READ_ONLY)
    private String requestCode;

    @NotBlank(message = "Guest name is required")
    @Size(max = 100, message = "Guest name must be at most 100 characters")
    private String guestName;

    @Pattern(regexp = Patterns.OPTIONAL_PHONE, message = Patterns.PHONE_MESSAGE)
    private String guestPhone;

    private Long patientId;

    @JsonProperty(access = JsonProperty.Access.READ_ONLY)
    private String patientCode;

    @JsonProperty(access = JsonProperty.Access.READ_ONLY)
    private String patientName;

    @JsonProperty(access = JsonProperty.Access.READ_ONLY)
    private boolean patientDeleted;

    private Long doctorId;

    @JsonProperty(access = JsonProperty.Access.READ_ONLY)
    private String doctorName;

    @FutureOrPresent(groups = OnCreate.class, message = "Visit date cannot be in the past")
    private LocalDate visitDate;

    @Size(max = 100, message = "Purpose must be at most 100 characters")
    private String purpose;

    @JsonProperty(access = JsonProperty.Access.READ_ONLY)
    private WalkInStatus status;

    @JsonProperty(access = JsonProperty.Access.READ_ONLY)
    private WalkInResponseType responseType;

    @JsonProperty(access = JsonProperty.Access.READ_ONLY)
    private Integer estimatedWaitMinutes;

    @JsonProperty(access = JsonProperty.Access.READ_ONLY)
    private LocalDate expectedDate;

    @JsonProperty(access = JsonProperty.Access.READ_ONLY)
    private LocalDateTime expectedAt;

    @JsonProperty(access = JsonProperty.Access.READ_ONLY)
    private LocalDateTime acceptedAt;

    @JsonProperty(access = JsonProperty.Access.READ_ONLY)
    private LocalDateTime checkedInAt;

    @JsonProperty(access = JsonProperty.Access.READ_ONLY)
    private LocalDateTime completedAt;

    @JsonProperty(access = JsonProperty.Access.READ_ONLY)
    private String doctorNote;
}
