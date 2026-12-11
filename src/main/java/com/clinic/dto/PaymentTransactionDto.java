package com.clinic.dto;

import com.clinic.enums.PaymentMethod;
import com.clinic.enums.TransactionSource;
import com.clinic.enums.TransactionStatus;
import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Getter
@Setter
public class PaymentTransactionDto extends AuditedDto {

    private String transactionCode;
    private TransactionSource sourceType;
    private TransactionStatus status;
    private Long patientId;
    private String patientName;
    private String patientCode;
    private String patientPhone;
    private boolean patientDeleted;
    private Long appointmentId;
    private Long admissionId;
    private String referenceCode;
    private BigDecimal amount;
    private PaymentMethod paymentMethod;
    private String paymentReference;
    private LocalDateTime paidAt;
    private String notes;
}
