package com.clinic.repository;

import com.clinic.entity.WalkInRequest;
import com.clinic.enums.WalkInStatus;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.EntityGraph;

import java.util.Collection;

public interface WalkInRequestRepository extends BaseRepository<WalkInRequest> {

    @Override
    @EntityGraph(attributePaths = {"patient", "doctor"})
    Page<WalkInRequest> findAll(Specification<WalkInRequest> spec, Pageable pageable);

    boolean existsByPatientIdAndStatusInAndDeletedFalse(Long patientId, Collection<WalkInStatus> statuses);
}
