package com.clinic.dto;

import com.clinic.enums.PaymentMethod;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Getter
@Setter
public class IpdPaymentRequest {

    @NotNull(message = "Payment amount is required")
    @DecimalMin(value = "0.01", message = "Payment amount must be greater than zero")
    private BigDecimal amount;

    @NotNull(message = "Payment method is required")
    private PaymentMethod paymentMethod = PaymentMethod.CASH;

    @Size(max = 100, message = "Payment reference must be at most 100 characters")
    private String paymentReference;

    private LocalDateTime paidAt;

    @Size(max = 255, message = "Notes must be at most 255 characters")
    private String notes;
}
