package com.clinic.repository;

import com.clinic.entity.IpdServiceItem;

public interface IpdServiceItemRepository extends BaseRepository<IpdServiceItem> {

    boolean existsByNameIgnoreCaseAndDeletedFalse(String name);

    boolean existsByNameIgnoreCaseAndDeletedFalseAndIdNot(String name, Long id);
}
