package com.clinic.repository;

import com.clinic.entity.IpdCharge;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface IpdChargeRepository extends BaseRepository<IpdCharge> {

    List<IpdCharge> findByAdmissionIdAndDeletedFalseOrderByChargeDateDescIdDesc(Long admissionId);

    List<IpdCharge> findByAdmissionIdInAndDeletedFalseOrderByChargeDateDescIdDesc(Collection<Long> admissionIds);

    Optional<IpdCharge> findByIdAndAdmissionIdAndDeletedFalse(Long id, Long admissionId);
}
