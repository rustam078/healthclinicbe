package com.clinic.mapper;

import com.clinic.dto.BedDto;
import com.clinic.dto.FloorDto;
import com.clinic.dto.IpdAdmissionDto;
import com.clinic.dto.RoomDto;
import com.clinic.dto.RoomTypeDto;
import com.clinic.entity.Bed;
import com.clinic.entity.Floor;
import com.clinic.entity.IpdAdmission;
import com.clinic.entity.Room;
import com.clinic.entity.RoomTypeEntity;
import com.clinic.util.Dates;

import org.mapstruct.AfterMapping;
import org.mapstruct.BeanMapping;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.MappingTarget;

/** IPD module: admissions, rooms and beds. */
@Mapper(config = EntityMapperConfig.class, imports = Dates.class)
public interface IpdMapper {

    // ---- admissions ---------------------------------------------------------------

    @Mapping(target = "patientId", source = "patient.id")
    @Mapping(target = "patientName", source = "patient.fullName")
    @Mapping(target = "patientCode", source = "patient.patientCode")
    @Mapping(target = "patientPhone", source = "patient.phone")
    @Mapping(target = "patientGender", source = "patient.gender")
    @Mapping(target = "patientAge", expression = "java(Dates.age(entity.getPatient().getDateOfBirth()))")
    @Mapping(target = "patientAgeText", expression = "java(Dates.ageText(entity.getPatient().getDateOfBirth()))")
    @Mapping(target = "patientDeleted", source = "patient.deleted")
    @Mapping(target = "doctorId", source = "doctor.id")
    @Mapping(target = "doctorName", source = "doctor.fullName")
    @Mapping(target = "bedId", source = "bed.id")
    @Mapping(target = "bedNumber", source = "bed.bedNumber")
    @Mapping(target = "floorName", source = "bed.room.floor.name")
    @Mapping(target = "roomNumber", source = "bed.room.roomNumber")
    @Mapping(target = "roomType", source = "bed.room.roomType.name")
    @Mapping(target = "dailyCharge", source = "bed.room.dailyCharge")
    @Mapping(target = "stays", ignore = true)
    @Mapping(target = "charges", ignore = true)
    @Mapping(target = "payments", ignore = true)
    @Mapping(target = "roomChargesTotal", ignore = true)
    @Mapping(target = "serviceChargesTotal", ignore = true)
    @Mapping(target = "subtotalAmount", ignore = true)
    @Mapping(target = "balanceDue", ignore = true)
    IpdAdmissionDto toDto(IpdAdmission entity);

    @Mapping(target = "patient", ignore = true)
    @Mapping(target = "doctor", ignore = true)
    @Mapping(target = "bed", ignore = true)
    @Mapping(target = "ipdCode", ignore = true)
    @Mapping(target = "status", ignore = true)
    @Mapping(target = "dischargedAt", ignore = true)
    @Mapping(target = "dischargeCondition", ignore = true)
    @Mapping(target = "dischargeNotes", ignore = true)
    @Mapping(target = "dischargeSummary", ignore = true)
    @Mapping(target = "roomChargesTotal", ignore = true)
    @Mapping(target = "serviceChargesTotal", ignore = true)
    @Mapping(target = "discountAmount", ignore = true)
    @Mapping(target = "discountReason", ignore = true)
    @Mapping(target = "netPayableAmount", ignore = true)
    @Mapping(target = "paidAmount", ignore = true)
    @Mapping(target = "paymentStatus", ignore = true)
    @Mapping(target = "paymentMethod", ignore = true)
    @Mapping(target = "paymentReference", ignore = true)
    @Mapping(target = "version", ignore = true)
    IpdAdmission toEntity(IpdAdmissionDto dto);

    @Mapping(target = "patient", ignore = true)
    @Mapping(target = "doctor", ignore = true)
    @Mapping(target = "bed", ignore = true)
    @Mapping(target = "ipdCode", ignore = true)
    @Mapping(target = "status", ignore = true)
    @Mapping(target = "dischargedAt", ignore = true)
    @Mapping(target = "dischargeCondition", ignore = true)
    @Mapping(target = "dischargeNotes", ignore = true)
    @Mapping(target = "dischargeSummary", ignore = true)
    @Mapping(target = "roomChargesTotal", ignore = true)
    @Mapping(target = "serviceChargesTotal", ignore = true)
    @Mapping(target = "discountAmount", ignore = true)
    @Mapping(target = "discountReason", ignore = true)
    @Mapping(target = "netPayableAmount", ignore = true)
    @Mapping(target = "paidAmount", ignore = true)
    @Mapping(target = "paymentStatus", ignore = true)
    @Mapping(target = "paymentMethod", ignore = true)
    @Mapping(target = "paymentReference", ignore = true)
    @Mapping(target = "version", ignore = true)
    void updateEntity(IpdAdmissionDto dto, @MappingTarget IpdAdmission entity);

    /** Copies only the discharge fields. */
    @BeanMapping(ignoreByDefault = true)
    @Mapping(target = "dischargedAt", source = "dischargedAt")
    @Mapping(target = "dischargeCondition", source = "dischargeCondition")
    @Mapping(target = "dischargeNotes", source = "dischargeNotes")
    @Mapping(target = "dischargeSummary", source = "dischargeSummary")
    void applyDischarge(IpdAdmissionDto dto, @MappingTarget IpdAdmission entity);

    @AfterMapping
    default void fillStay(IpdAdmission entity, @MappingTarget IpdAdmissionDto dto) {
        dto.setStayDays(entity.stayDays());
        dto.setEstimatedCharges(entity.estimatedCharges());
    }

    // ---- room types, floors, rooms & beds -----------------------------------------

    RoomTypeDto toDto(RoomTypeEntity entity);

    RoomTypeEntity toEntity(RoomTypeDto dto);

    void updateEntity(RoomTypeDto dto, @MappingTarget RoomTypeEntity entity);

    @Mapping(target = "roomCount", ignore = true)
    @Mapping(target = "bedCount", ignore = true)
    FloorDto toDto(Floor entity);

    Floor toEntity(FloorDto dto);

    void updateEntity(FloorDto dto, @MappingTarget Floor entity);

    @Mapping(target = "floorId", source = "floor.id")
    @Mapping(target = "floorNumber", source = "floor.floorNumber")
    @Mapping(target = "floorName", source = "floor.name")
    @Mapping(target = "roomTypeId", source = "roomType.id")
    @Mapping(target = "roomType", source = "roomType.name")
    @Mapping(target = "initialBeds", ignore = true)
    RoomDto toDto(Room entity);

    @Mapping(target = "floor", ignore = true)
    @Mapping(target = "roomType", ignore = true)
    @Mapping(target = "beds", ignore = true)
    Room toEntity(RoomDto dto);

    @Mapping(target = "floor", ignore = true)
    @Mapping(target = "roomType", ignore = true)
    @Mapping(target = "beds", ignore = true)
    void updateEntity(RoomDto dto, @MappingTarget Room entity);

    @Mapping(target = "roomId", source = "room.id")
    @Mapping(target = "floorId", source = "room.floor.id")
    @Mapping(target = "floorNumber", source = "room.floor.floorNumber")
    @Mapping(target = "floorName", source = "room.floor.name")
    @Mapping(target = "roomNumber", source = "room.roomNumber")
    @Mapping(target = "roomTypeId", source = "room.roomType.id")
    @Mapping(target = "roomType", source = "room.roomType.name")
    @Mapping(target = "dailyCharge", source = "room.dailyCharge")
    BedDto toDto(Bed entity);

    @Mapping(target = "room", ignore = true)
    @Mapping(target = "status", ignore = true)
    Bed toEntity(BedDto dto);

    @Mapping(target = "room", ignore = true)
    @Mapping(target = "status", ignore = true)
    void updateEntity(BedDto dto, @MappingTarget Bed entity);
}
