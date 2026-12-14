package com.clinic.repository;

import com.clinic.entity.Floor;

import java.util.List;
import java.util.Optional;

public interface FloorRepository extends BaseRepository<Floor> {

    boolean existsByFloorNumberAndDeletedFalse(Integer floorNumber);

    boolean existsByFloorNumberAndDeletedFalseAndIdNot(Integer floorNumber, Long id);

    boolean existsByNameIgnoreCaseAndDeletedFalse(String name);

    boolean existsByNameIgnoreCaseAndDeletedFalseAndIdNot(String name, Long id);

    Optional<Floor> findFirstByFloorNumberAndDeletedFalse(Integer floorNumber);

    List<Floor> findAllByDeletedFalseOrderByFloorNumberAsc();
}
