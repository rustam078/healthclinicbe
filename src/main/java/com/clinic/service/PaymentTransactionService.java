package com.clinic.service;

import com.clinic.dto.PageResponse;
import com.clinic.dto.PaymentTransactionDto;
import com.clinic.dto.RevenueSummaryDto;
import com.clinic.dto.SearchFilter;
import com.clinic.entity.Appointment;
import com.clinic.entity.IpdAdmission;
import com.clinic.entity.PaymentTransaction;
import com.clinic.enums.PaymentMethod;
import com.clinic.enums.TransactionSource;
import com.clinic.enums.TransactionStatus;
import com.clinic.repository.PaymentTransactionRepository;
import com.clinic.repository.ReportQueries;
import com.clinic.repository.Specs;
import com.clinic.util.CodeGenerator;
import com.clinic.util.CodeGenerator.CodeType;
import com.clinic.util.Enums;
import lombok.RequiredArgsConstructor;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

/** Central ledger of all clinic payments (OPD booking fees, IPD interim payments, IPD discharge settlements). */
@Service
@RequiredArgsConstructor
public class PaymentTransactionService {

    private final PaymentTransactionRepository repository;
    private final CrudSupport crud;
    private final CodeGenerator codeGenerator;
    private final ReportQueries reportQueries;

    @Transactional(readOnly = true)
    public PageResponse<PaymentTransactionDto> page(SearchFilter filter) {
        return crud.page(repository, filterSpec(filter, true),
                filter.toPageable("paidAt,desc;id,desc"), PaymentTransactionService::toDto);
    }

    @Transactional(readOnly = true)
    public RevenueSummaryDto summary(SearchFilter filter) {
        Specification<PaymentTransaction> completedSpec = Specs.all(
                Specs.notDeleted(),
                Specs.eq("status", TransactionStatus.COMPLETED),
                filterSpec(filter, false));
        BigDecimal total = reportQueries.sum(PaymentTransaction.class, completedSpec, "amount");
        long count = repository.count(completedSpec);
        Map<String, BigDecimal> bySource = reportQueries.sumBy(PaymentTransaction.class, completedSpec, "sourceType", "amount");
        Map<String, BigDecimal> byMethod = reportQueries.sumBy(PaymentTransaction.class, completedSpec, "paymentMethod", "amount");
        return new RevenueSummaryDto(total, count, bySource, byMethod);
    }

    @Transactional(readOnly = true)
    public Map<String, BigDecimal> dailyTrend(LocalDate from, LocalDate to) {
        SearchFilter filter = new SearchFilter();
        filter.setFrom(from);
        filter.setTo(to);
        Specification<PaymentTransaction> completedSpec = Specs.all(
                Specs.notDeleted(),
                Specs.eq("status", TransactionStatus.COMPLETED),
                filterSpec(filter, false));
        return reportQueries.sumByDay(PaymentTransaction.class, completedSpec, "paidAt", "amount");
    }

    /** Records an OPD fee transaction automatically at booking when fee > 0. */
    @Transactional
    public PaymentTransaction recordAppointmentFee(Appointment appointment, PaymentMethod method) {
        if (appointment.getFee() == null || appointment.getFee().compareTo(BigDecimal.ZERO) <= 0) {
            return null;
        }
        PaymentTransaction txn = base(
                TransactionSource.APPOINTMENT,
                appointment.getPatient(),
                appointment.getAppointmentCode(),
                appointment.getFee(),
                method != null ? method : PaymentMethod.CASH,
                null,
                LocalDateTime.now(),
                "OPD Consultation · Token " + appointment.getTokenNumber());
        txn.setAppointment(appointment);
        return repository.saveAndFlush(txn);
    }

    /** Voids any completed transaction tied to a deleted appointment and clears its FK before deleting the booking. */
    @Transactional
    public void voidAppointmentTransactions(Appointment appointment, String reason) {
        List<PaymentTransaction> active = repository.findByAppointmentIdAndStatusAndDeletedFalse(
                appointment.getId(), TransactionStatus.COMPLETED);
        for (PaymentTransaction txn : active) {
            txn.setStatus(TransactionStatus.VOIDED);
            txn.setAppointment(null);
            txn.setNotes(reason);
            repository.saveAndFlush(txn);
        }
    }

    /** Records an IPD interim or final discharge payment against an admission. */
    @Transactional
    public PaymentTransaction recordIpdPayment(IpdAdmission admission, TransactionSource source, BigDecimal amount,
                                               PaymentMethod method, String reference, LocalDateTime paidAt, String notes) {
        PaymentTransaction txn = base(
                source,
                admission.getPatient(),
                admission.getIpdCode(),
                amount,
                method != null ? method : PaymentMethod.CASH,
                reference,
                paidAt != null ? paidAt : LocalDateTime.now(),
                notes);
        txn.setAdmission(admission);
        return repository.saveAndFlush(txn);
    }

    public static PaymentTransactionDto toDto(PaymentTransaction txn) {
        PaymentTransactionDto dto = new PaymentTransactionDto();
        dto.setId(txn.getId());
        dto.setTransactionCode(txn.getTransactionCode());
        dto.setSourceType(txn.getSourceType());
        dto.setStatus(txn.getStatus());
        dto.setPatientId(txn.getPatient().getId());
        dto.setPatientName(txn.getPatient().getFullName());
        dto.setPatientCode(txn.getPatient().getPatientCode());
        dto.setPatientPhone(txn.getPatient().getPhone());
        dto.setPatientDeleted(txn.getPatient().isDeleted());
        dto.setAppointmentId(txn.getAppointment() == null ? null : txn.getAppointment().getId());
        dto.setAdmissionId(txn.getAdmission() == null ? null : txn.getAdmission().getId());
        dto.setReferenceCode(txn.getReferenceCode());
        dto.setAmount(txn.getAmount());
        dto.setPaymentMethod(txn.getPaymentMethod());
        dto.setPaymentReference(txn.getPaymentReference());
        dto.setPaidAt(txn.getPaidAt());
        dto.setNotes(txn.getNotes());
        dto.setCreatedAt(txn.getCreatedAt());
        dto.setUpdatedAt(txn.getUpdatedAt());
        dto.setCreatedBy(txn.getCreatedBy());
        dto.setUpdatedBy(txn.getUpdatedBy());
        return dto;
    }

    private PaymentTransaction base(TransactionSource source, com.clinic.entity.Patient patient, String referenceCode,
                                    BigDecimal amount, PaymentMethod method, String paymentRef, LocalDateTime paidAt, String notes) {
        PaymentTransaction txn = new PaymentTransaction();
        txn.setTransactionCode(codeGenerator.next(CodeType.TRANSACTION));
        txn.setSourceType(source);
        txn.setStatus(TransactionStatus.COMPLETED);
        txn.setPatient(patient);
        txn.setReferenceCode(referenceCode);
        txn.setAmount(amount.setScale(2, RoundingMode.HALF_UP));
        txn.setPaymentMethod(method);
        txn.setPaymentReference(trimToNull(paymentRef));
        txn.setPaidAt(paidAt);
        txn.setNotes(trimToNull(notes));
        return txn;
    }

    private Specification<PaymentTransaction> filterSpec(SearchFilter filter, boolean includeStatus) {
        return Specs.all(
                Specs.containsAny(filter.getSearch(),
                        "transactionCode", "referenceCode", "paymentReference",
                        "patient.fullName", "patient.phone", "patient.patientCode"),
                includeStatus ? Specs.eq("status", Enums.parse(TransactionStatus.class, filter.getStatus())) : null,
                Specs.eq("sourceType", Enums.parse(TransactionSource.class, filter.getType())),
                Specs.eq("paymentMethod", Enums.parse(PaymentMethod.class, filter.getPaymentMethod())),
                Specs.eq("patient.id", filter.getPatientId()),
                Specs.eq("admission.id", filter.getAdmissionId()),
                Specs.dateTimeBetween("paidAt", filter.getFrom(), filter.getTo()));
    }

    private static String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
