package com.clinic.mapper;

import com.clinic.dto.WalkInRequestDto;
import com.clinic.entity.WalkInRequest;

import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper(config = EntityMapperConfig.class)
public interface WalkInMapper {

    @Mapping(target = "patientId", source = "patient.id")
    @Mapping(target = "patientCode", source = "patient.patientCode")
    @Mapping(target = "patientName", source = "patient.fullName")
    @Mapping(target = "patientDeleted", expression = "java(entity.getPatient() != null && entity.getPatient().isDeleted())")
    @Mapping(target = "doctorId", source = "doctor.id")
    @Mapping(target = "doctorName", source = "doctor.fullName")
    WalkInRequestDto toDto(WalkInRequest entity);

    @Mapping(target = "patient", ignore = true)
    @Mapping(target = "doctor", ignore = true)
    @Mapping(target = "requestCode", ignore = true)
    @Mapping(target = "status", ignore = true)
    @Mapping(target = "responseType", ignore = true)
    @Mapping(target = "estimatedWaitMinutes", ignore = true)
    @Mapping(target = "expectedDate", ignore = true)
    @Mapping(target = "expectedAt", ignore = true)
    @Mapping(target = "acceptedAt", ignore = true)
    @Mapping(target = "checkedInAt", ignore = true)
    @Mapping(target = "completedAt", ignore = true)
    @Mapping(target = "doctorNote", ignore = true)
    @Mapping(target = "version", ignore = true)
    WalkInRequest toEntity(WalkInRequestDto dto);
}
