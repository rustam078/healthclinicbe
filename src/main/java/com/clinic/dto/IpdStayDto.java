package com.clinic.dto;

import com.clinic.enums.RoomType;
import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Getter
@Setter
public class IpdStayDto {
    private Long id;
    private Long bedId;
    private String roomNumber;
    private RoomType roomType;
    private String bedNumber;
    private BigDecimal dailyRate;
    private LocalDateTime startedAt;
    private LocalDateTime endedAt;
    private String transferNote;
    private Long days;
    private BigDecimal amount;
    private Boolean current;
}
