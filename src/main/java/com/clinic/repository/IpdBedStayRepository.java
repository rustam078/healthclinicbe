package com.clinic.repository;

import com.clinic.entity.IpdBedStay;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface IpdBedStayRepository extends JpaRepository<IpdBedStay, Long> {

    List<IpdBedStay> findByAdmissionIdAndDeletedFalseOrderByStartedAtAscIdAsc(Long admissionId);

    List<IpdBedStay> findByAdmissionIdInAndDeletedFalseOrderByStartedAtAscIdAsc(Collection<Long> admissionIds);

    Optional<IpdBedStay> findFirstByAdmissionIdAndEndedAtIsNullAndDeletedFalse(Long admissionId);
}
