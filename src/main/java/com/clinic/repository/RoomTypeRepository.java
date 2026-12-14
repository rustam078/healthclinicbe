package com.clinic.repository;

import com.clinic.entity.RoomTypeEntity;

import java.util.Optional;

public interface RoomTypeRepository extends BaseRepository<RoomTypeEntity> {

    boolean existsByNameIgnoreCaseAndDeletedFalse(String name);

    boolean existsByNameIgnoreCaseAndDeletedFalseAndIdNot(String name, Long id);

    Optional<RoomTypeEntity> findFirstByNameIgnoreCaseAndDeletedFalse(String name);
}
