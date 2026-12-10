package com.clinic.repository;

import com.clinic.entity.WalkInRequest;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.EntityGraph;

public interface WalkInRequestRepository extends BaseRepository<WalkInRequest> {

    @Override
    @EntityGraph(attributePaths = {"patient", "doctor"})
    Page<WalkInRequest> findAll(Specification<WalkInRequest> spec, Pageable pageable);
}
