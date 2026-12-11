package com.clinic.repository;

import com.clinic.entity.PaymentTransaction;
import com.clinic.enums.TransactionStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.EntityGraph;

import java.util.Collection;
import java.util.List;

public interface PaymentTransactionRepository extends BaseRepository<PaymentTransaction> {

    @Override
    @EntityGraph(attributePaths = {"patient", "appointment", "admission"})
    Page<PaymentTransaction> findAll(Specification<PaymentTransaction> spec, Pageable pageable);

    List<PaymentTransaction> findByAdmissionIdAndStatusAndDeletedFalseOrderByPaidAtDescIdDesc(
            Long admissionId, TransactionStatus status);

    List<PaymentTransaction> findByAdmissionIdInAndStatusAndDeletedFalseOrderByPaidAtDescIdDesc(
            Collection<Long> admissionIds, TransactionStatus status);

    List<PaymentTransaction> findByAppointmentIdAndStatusAndDeletedFalse(
            Long appointmentId, TransactionStatus status);
}
