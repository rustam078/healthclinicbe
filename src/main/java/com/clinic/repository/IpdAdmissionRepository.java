package com.clinic.repository;

import com.clinic.entity.IpdAdmission;
import com.clinic.enums.IpdStatus;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.EntityGraph;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface IpdAdmissionRepository extends BaseRepository<IpdAdmission> {

    @Override
    @EntityGraph(attributePaths = {"patient", "doctor", "bed", "bed.room", "bed.room.floor", "bed.room.roomType"})
    Page<IpdAdmission> findAll(Specification<IpdAdmission> spec, Pageable pageable);

    @Override
    @EntityGraph(attributePaths = {"bed", "bed.room", "bed.room.floor", "bed.room.roomType"})
    List<IpdAdmission> findAll(Specification<IpdAdmission> spec);

    @EntityGraph(attributePaths = {"patient", "bed"})
    List<IpdAdmission> findByStatusAndDeletedFalse(IpdStatus status);

    List<IpdAdmission> findByPatientIdInAndStatusAndDeletedFalse(Collection<Long> patientIds, IpdStatus status);

    Optional<IpdAdmission> findFirstByPatientIdAndStatusAndDeletedFalse(Long patientId, IpdStatus status);

    boolean existsByPatientIdAndStatusAndDeletedFalse(Long patientId, IpdStatus status);

    long countByStatusAndDeletedFalse(IpdStatus status);
}
