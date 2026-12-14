package com.clinic.repository;

import com.clinic.entity.Room;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.EntityGraph;

public interface RoomRepository extends BaseRepository<Room> {

    @Override
    @EntityGraph(attributePaths = {"floor", "roomType"})
    Page<Room> findAll(Specification<Room> spec, Pageable pageable);

    boolean existsByFloorIdAndDeletedFalse(Long floorId);

    boolean existsByRoomTypeIdAndDeletedFalse(Long roomTypeId);

    long countByFloorIdAndDeletedFalse(Long floorId);
}
