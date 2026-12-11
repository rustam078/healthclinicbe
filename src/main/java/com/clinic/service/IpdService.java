package com.clinic.service;

import com.clinic.dto.BedDto;
import com.clinic.dto.IpdAdmissionDto;
import com.clinic.dto.IpdChargeDto;
import com.clinic.dto.IpdPaymentRequest;
import com.clinic.dto.IpdStayDto;
import com.clinic.dto.IpdTransferDto;
import com.clinic.dto.PageResponse;
import com.clinic.dto.PaymentTransactionDto;
import com.clinic.dto.ReportDto;
import com.clinic.dto.RoomDto;
import com.clinic.dto.SearchFilter;
import com.clinic.dto.StatusChangeDto;
import com.clinic.entity.Appointment;
import com.clinic.entity.Bed;
import com.clinic.entity.IpdAdmission;
import com.clinic.entity.IpdBedStay;
import com.clinic.entity.IpdCharge;
import com.clinic.entity.PaymentTransaction;
import com.clinic.entity.Room;
import com.clinic.enums.AppointmentStatus;
import com.clinic.enums.BedStatus;
import com.clinic.enums.IpdStatus;
import com.clinic.enums.PaymentMethod;
import com.clinic.enums.PaymentStatus;
import com.clinic.enums.RoomType;
import com.clinic.enums.TransactionSource;
import com.clinic.enums.TransactionStatus;
import com.clinic.exception.BusinessException;
import com.clinic.mapper.IpdMapper;
import com.clinic.repository.AppointmentRepository;
import com.clinic.repository.BedRepository;
import com.clinic.repository.IpdAdmissionRepository;
import com.clinic.repository.IpdBedStayRepository;
import com.clinic.repository.IpdChargeRepository;
import com.clinic.repository.PaymentTransactionRepository;
import com.clinic.repository.ReportQueries;
import com.clinic.repository.RoomRepository;
import com.clinic.repository.Specs;
import com.clinic.util.CodeGenerator;
import com.clinic.util.CodeGenerator.CodeType;
import com.clinic.util.Enums;
import com.clinic.util.WorkflowStatus;

import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

/** IPD module: admissions and discharge, reports, and the rooms and beds they use. */
@Service
@RequiredArgsConstructor
public class IpdService {

    private static final String TYPE = "IPD_ADMISSION";

    private final IpdAdmissionRepository admissionRepository;
    private final AppointmentRepository appointmentRepository;
    private final IpdBedStayRepository stayRepository;
    private final IpdChargeRepository chargeRepository;
    private final PaymentTransactionRepository transactionRepository;
    private final RoomRepository roomRepository;
    private final BedRepository bedRepository;
    private final IpdMapper mapper;
    private final CrudSupport crud;
    private final PatientService patientService;
    private final SettingsService settingsService;
    private final PaymentTransactionService transactionService;
    private final ActivityService activityService;
    private final CodeGenerator codeGenerator;
    private final ReportQueries reportQueries;

    // ---- admissions -----------------------------------------------------------------------

    @Transactional(readOnly = true)
    public PageResponse<IpdAdmissionDto> page(SearchFilter filter) {
        Page<IpdAdmission> page = admissionRepository.findAll(
                Specs.all(Specs.notDeleted(), admissionSpec(filter)),
                filter.toPageable("admittedAt,desc"));
        List<IpdAdmissionDto> content = enrichDtos(page.getContent());
        return new PageResponse<>(content, page.getNumber(), page.getSize(), page.getTotalElements(), page.getTotalPages());
    }

    @Transactional(readOnly = true)
    public IpdAdmissionDto get(Long id) {
        return toDetailedDto(findAdmission(id));
    }

    @Transactional
    public IpdAdmissionDto admit(IpdAdmissionDto dto) {
        if (admissionRepository.existsByPatientIdAndStatusAndDeletedFalse(dto.getPatientId(), IpdStatus.ADMITTED)) {
            throw BusinessException.conflict("This patient is already admitted");
        }
        IpdAdmission admission = mapper.toEntity(dto);
        admission.setPatient(patientService.find(dto.getPatientId()));
        admission.setDoctor(settingsService.clinicDoctor());
        admission.setIpdCode(codeGenerator.next(CodeType.IPD));
        admission.setStatus(IpdStatus.ADMITTED);
        admission.setBed(occupy(dto.getBedId()));
        IpdAdmission saved = saveAndLog(admission, "CREATED", "Admitted (" + admission.getIpdCode() + ") to bed " + bedLabel(admission.getBed()));
        stayRepository.saveAndFlush(IpdBedStay.start(saved, saved.getBed(), saved.getAdmittedAt(), null));
        syncAppointmentsOnAdmit(saved);
        return toDetailedDto(saved);
    }

    /** Edits an active admission; a different bed records a transfer segment from the current time. */
    @Transactional
    public IpdAdmissionDto update(Long id, IpdAdmissionDto dto) {
        IpdAdmission admission = findAdmission(id);
        ensureEditable(admission, dto);
        List<IpdBedStay> stays = stayRepository.findByAdmissionIdAndDeletedFalseOrderByStartedAtAscIdAsc(id);
        if (stays.size() > 1 && dto.getAdmittedAt().isAfter(stays.get(1).getStartedAt())) {
            throw BusinessException.badRequest("Admission time cannot be after the first bed shift");
        }
        mapper.updateEntity(dto, admission);
        if (!stays.isEmpty()) {
            stays.get(0).setStartedAt(dto.getAdmittedAt());
            stayRepository.saveAndFlush(stays.get(0));
        }
        boolean shifted = !admission.getBed().getId().equals(dto.getBedId());
        if (shifted) {
            IpdBedStay currentStay = findOpenStay(id);
            LocalDateTime shiftAt = LocalDateTime.now();
            if (shiftAt.isBefore(currentStay.getStartedAt())) {
                shiftAt = currentStay.getStartedAt();
            }
            Bed previousBed = admission.getBed();
            rotateBed(admission, currentStay, dto.getBedId(), shiftAt, null);
            IpdAdmission saved = saveAndLog(admission, "TRANSFERRED",
                    "Shifted bed from " + bedLabel(previousBed) + " to " + bedLabel(admission.getBed()));
            return toDetailedDto(saved);
        }
        return toDetailedDto(saveAndLog(admission, "UPDATED", "IPD admission " + admission.getIpdCode() + " updated"));
    }

    /** Shifts an admitted patient to another bed, closing the current stay segment and snapshotting the new room rate. */
    @Transactional
    public IpdAdmissionDto transferBed(Long id, IpdTransferDto dto) {
        IpdAdmission admission = findAdmission(id);
        if (admission.getStatus() != IpdStatus.ADMITTED) {
            throw BusinessException.conflict("Discharged patient cannot change beds");
        }
        if (admission.getBed().getId().equals(dto.getBedId())) {
            throw BusinessException.badRequest("Select a different bed to shift the patient");
        }
        IpdBedStay currentStay = findOpenStay(id);
        if (dto.getTransferredAt().isBefore(currentStay.getStartedAt())) {
            throw BusinessException.badRequest("Transfer time cannot be before the current bed stay started");
        }
        Bed previousBed = admission.getBed();
        String note = trimToNull(dto.getNote());
        rotateBed(admission, currentStay, dto.getBedId(), dto.getTransferredAt(), note);
        String description = "Shifted bed from " + bedLabel(previousBed) + " to " + bedLabel(admission.getBed())
                + (note == null ? "" : " — " + note);
        return toDetailedDto(saveAndLog(admission, "TRANSFERRED", description));
    }

    /** Records a partial/interim payment while the patient is admitted; cannot exceed the current running balance. */
    @Transactional
    public IpdAdmissionDto collectPayment(Long id, IpdPaymentRequest req) {
        IpdAdmission admission = findAdmission(id);
        if (admission.getStatus() != IpdStatus.ADMITTED) {
            throw BusinessException.conflict("Cannot record interim payment on a discharged admission");
        }
        LocalDateTime paidAt = req.getPaidAt() != null ? req.getPaidAt() : LocalDateTime.now();
        if (paidAt.isBefore(admission.getAdmittedAt())) {
            throw BusinessException.badRequest("Payment date cannot be before the admission time");
        }

        List<IpdBedStay> stays = stayRepository.findByAdmissionIdAndDeletedFalseOrderByStartedAtAscIdAsc(id);
        BigDecimal roomTotal = calculateRoomTotal(admission, stays);
        BigDecimal serviceTotal = chargeRepository.findByAdmissionIdAndDeletedFalseOrderByChargeDateDescIdDesc(id)
                .stream().map(IpdCharge::getTotalAmount).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal subtotal = roomTotal.add(serviceTotal);

        BigDecimal alreadyPaid = sumCompletedPayments(id);
        BigDecimal balanceDue = subtotal.subtract(alreadyPaid);
        BigDecimal amount = req.getAmount().setScale(2, RoundingMode.HALF_UP);
        if (amount.compareTo(balanceDue) > 0) {
            throw BusinessException.badRequest("Payment (" + amount.stripTrailingZeros().toPlainString()
                    + ") exceeds current remaining balance (" + balanceDue.stripTrailingZeros().toPlainString() + ")");
        }

        PaymentMethod method = req.getPaymentMethod() != null ? req.getPaymentMethod() : PaymentMethod.CASH;
        PaymentTransaction txn = transactionService.recordIpdPayment(
                admission, TransactionSource.IPD_INTERIM, amount, method, req.getPaymentReference(), paidAt, req.getNotes());
        admission.setPaidAmount(alreadyPaid.add(amount).setScale(2, RoundingMode.HALF_UP));

        IpdAdmission saved = saveAndLog(admission, "PAYMENT_RECEIVED",
                "Received interim payment " + amount.stripTrailingZeros().toPlainString()
                        + " (" + Enums.label(method) + " · " + txn.getTransactionCode() + ")");
        return toDetailedDto(saved);
    }

    @Transactional
    public IpdAdmissionDto discharge(Long id, IpdAdmissionDto dto) {
        IpdAdmission admission = findAdmission(id);
        ensureDischargeable(admission, dto);
        List<IpdBedStay> stays = stayRepository.findByAdmissionIdAndDeletedFalseOrderByStartedAtAscIdAsc(id);
        IpdBedStay currentStay = stays.stream().filter(stay -> stay.getEndedAt() == null).findFirst().orElse(null);
        if (currentStay != null && dto.getDischargedAt().isBefore(currentStay.getStartedAt())) {
            throw BusinessException.badRequest("Discharge time cannot be before the last bed shift time");
        }
        mapper.applyDischarge(dto, admission);
        admission.setStatus(IpdStatus.DISCHARGED);
        admission.getBed().setStatus(BedStatus.AVAILABLE);
        if (currentStay != null) {
            currentStay.setEndedAt(admission.getDischargedAt());
            stayRepository.saveAndFlush(currentStay);
        }

        BigDecimal roomTotal = calculateRoomTotal(admission, stays);
        List<IpdCharge> charges = chargeRepository.findByAdmissionIdAndDeletedFalseOrderByChargeDateDescIdDesc(id);
        BigDecimal serviceTotal = charges.stream().map(IpdCharge::getTotalAmount).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal subtotal = roomTotal.add(serviceTotal);

        BigDecimal alreadyPaid = sumCompletedPayments(id);
        if (subtotal.compareTo(alreadyPaid) < 0) {
            throw BusinessException.badRequest("Calculated bill total (" + subtotal.stripTrailingZeros().toPlainString()
                    + ") cannot be less than already paid amount (" + alreadyPaid.stripTrailingZeros().toPlainString() + ")");
        }

        BigDecimal discount = dto.getDiscountAmount() == null
                ? BigDecimal.ZERO
                : dto.getDiscountAmount().setScale(2, RoundingMode.HALF_UP);
        if (discount.compareTo(BigDecimal.ZERO) < 0) {
            throw BusinessException.badRequest("Discount cannot be negative");
        }
        BigDecimal maxDiscount = subtotal.subtract(alreadyPaid);
        if (discount.compareTo(maxDiscount) > 0) {
            throw BusinessException.badRequest("Discount cannot reduce the net bill below the "
                    + alreadyPaid.stripTrailingZeros().toPlainString() + " already paid");
        }
        BigDecimal netPayable = subtotal.subtract(discount).setScale(2, RoundingMode.HALF_UP);
        BigDecimal finalDue = netPayable.subtract(alreadyPaid).setScale(2, RoundingMode.HALF_UP);
        PaymentMethod method = dto.getPaymentMethod() != null ? dto.getPaymentMethod() : PaymentMethod.CASH;

        if (finalDue.compareTo(BigDecimal.ZERO) > 0) {
            transactionService.recordIpdPayment(
                    admission,
                    TransactionSource.IPD_DISCHARGE,
                    finalDue,
                    method,
                    dto.getPaymentReference(),
                    admission.getDischargedAt(),
                    "Final discharge settlement");
        }

        admission.setRoomChargesTotal(roomTotal);
        admission.setServiceChargesTotal(serviceTotal);
        admission.setDiscountAmount(discount);
        admission.setDiscountReason(trimToNull(dto.getDiscountReason()));
        admission.setNetPayableAmount(netPayable);
        admission.setPaidAmount(netPayable);
        admission.setPaymentStatus(PaymentStatus.PAID);
        admission.setPaymentMethod(method);
        admission.setPaymentReference(trimToNull(dto.getPaymentReference()));

        String discountNote = discount.compareTo(BigDecimal.ZERO) > 0 ? " · Discount " + discount.stripTrailingZeros().toPlainString() : "";
        String settlementNote = finalDue.compareTo(BigDecimal.ZERO) > 0
                ? " · Final " + finalDue.stripTrailingZeros().toPlainString() + " (" + Enums.label(method) + "), Total Paid " + netPayable.stripTrailingZeros().toPlainString()
                : " · Settled in full (" + netPayable.stripTrailingZeros().toPlainString() + ")";
        IpdAdmission saved = saveAndLog(admission, "DISCHARGED", "Discharged (" + admission.getIpdCode() + ") - "
                + Enums.label(admission.getDischargeCondition()) + discountNote + settlementNote);
        syncAppointmentsOnDischarge(saved);
        return toDetailedDto(saved);
    }

    @Transactional(readOnly = true)
    public ReportDto<IpdAdmissionDto> report(SearchFilter filter) {
        filter.withDefaultPeriod();
        Specification<IpdAdmission> spec = Specs.all(Specs.notDeleted(), admissionSpec(filter));
        List<IpdAdmission> all = admissionRepository.findAll(spec);
        return new ReportDto<>(reportQueries.countWithTotal(IpdAdmission.class, spec, "status"), breakdown(spec),
                reportQueries.countByDay(IpdAdmission.class, spec, "admittedAt"), amounts(all), page(filter));
    }

    // ---- rooms ------------------------------------------------------------------------------

    @Transactional(readOnly = true)
    public PageResponse<RoomDto> rooms(SearchFilter filter) {
        PageResponse<RoomDto> page = crud.page(roomRepository, roomSpec(filter), filter.toPageable("roomNumber,asc"), mapper::toDto);
        attachOccupants(page.content().stream().map(RoomDto::getBeds).flatMap(Collection::stream).toList());
        return page;
    }

    /** Creates a room and, optionally, its first beds numbered 1..n. */
    @Transactional
    public RoomDto createRoom(RoomDto dto) {
        Room room = mapper.toEntity(dto);
        room.setActive(dto.getActive() == null || dto.getActive());
        Room saved = crud.save(roomRepository, room);
        int count = dto.getInitialBeds() == null ? 0 : dto.getInitialBeds();
        IntStream.rangeClosed(1, count).forEach(number -> addBed(saved, String.valueOf(number)));
        logSettings("ROOM", saved.getId(), "Room " + saved.getRoomNumber() + " created");
        return mapper.toDto(saved);
    }

    @Transactional
    public RoomDto updateRoom(Long id, RoomDto dto) {
        Room room = crud.find(roomRepository, id, "Room");
        mapper.updateEntity(dto, room);
        room.setActive(dto.getActive() == null || dto.getActive());
        logSettings("ROOM", id, "Room " + room.getRoomNumber() + " updated");
        return mapper.toDto(crud.save(roomRepository, room));
    }

    /** Removes a room and its beds (not allowed while a bed is occupied). */
    @Transactional
    public void deleteRoom(Long id) {
        Room room = crud.find(roomRepository, id, "Room");
        if (room.getBeds().stream().anyMatch(bed -> bed.getStatus() == BedStatus.OCCUPIED)) {
            throw BusinessException.conflict("Room " + room.getRoomNumber() + " has occupied beds and cannot be removed");
        }
        room.getBeds().forEach(bed -> bed.setDeleted(true));
        crud.softDelete(roomRepository, room);
        logSettings("ROOM", id, "Room " + room.getRoomNumber() + " removed");
    }

    // ---- beds --------------------------------------------------------------------------------

    @Transactional(readOnly = true)
    public PageResponse<BedDto> beds(SearchFilter filter) {
        PageResponse<BedDto> page = crud.page(bedRepository, bedSpec(filter), filter.toPageable("room.roomNumber,asc;bedNumber,asc"), mapper::toDto);
        attachOccupants(page.content());
        return page;
    }

    @Transactional(readOnly = true)
    public BedDto bed(Long id) {
        return mapper.toDto(findBed(id));
    }

    @Transactional
    public BedDto createBed(BedDto dto) {
        Room room = crud.find(roomRepository, dto.getRoomId(), "Room");
        return mapper.toDto(addBed(room, dto.getBedNumber()));
    }

    @Transactional
    public BedDto updateBed(Long id, BedDto dto) {
        Bed bed = findBed(id);
        mapper.updateEntity(dto, bed);
        return mapper.toDto(saveBed(bed, "Bed " + bedLabel(bed) + " renamed"));
    }

    @Transactional
    public void deleteBed(Long id) {
        Bed bed = findBed(id);
        if (bed.getStatus() == BedStatus.OCCUPIED) {
            throw BusinessException.conflict("Bed " + bed.getBedNumber() + " is occupied and cannot be removed");
        }
        bed.setDeleted(true);
        saveBed(bed, "Bed " + bedLabel(bed) + " removed");
    }

    /** Available / reserved / maintenance; OCCUPIED is only set by admission and cleared by discharge. */
    @Transactional
    public BedDto changeBedStatus(Long id, StatusChangeDto change) {
        Bed bed = findBed(id);
        bed.setStatus(WorkflowStatus.transition(bed.getStatus(), BedStatus.class, change.status()));
        return mapper.toDto(saveBed(bed, "Bed " + bedLabel(bed) + " marked " + Enums.label(bed.getStatus()).toLowerCase()));
    }

    // ---- admission helpers ------------------------------------------------------------------------

    private IpdAdmission findAdmission(Long id) {
        return crud.find(admissionRepository, id, "IPD admission");
    }

    private Specification<IpdAdmission> admissionSpec(SearchFilter filter) {
        return Specs.all(
                Specs.containsAny(filter.getSearch(), "ipdCode", "patient.fullName", "patient.phone", "patient.patientCode"),
                Specs.eq("status", Enums.parse(IpdStatus.class, filter.getStatus())),
                Specs.eq("patient.id", filter.getPatientId()),
                Specs.eq("bed.room.id", filter.getRoomId()),
                Specs.eq("bed.room.roomType", Enums.parse(RoomType.class, filter.getType())),
                Specs.dateTimeBetween("admittedAt", filter.getFrom(), filter.getTo()));
    }

    private void ensureEditable(IpdAdmission admission, IpdAdmissionDto dto) {
        if (admission.getStatus() == IpdStatus.DISCHARGED) {
            throw BusinessException.conflict("A discharged admission can no longer be edited");
        }
        if (!admission.getPatient().getId().equals(dto.getPatientId())) {
            throw BusinessException.badRequest("The patient of an admission cannot be changed");
        }
    }

    private void ensureDischargeable(IpdAdmission admission, IpdAdmissionDto dto) {
        if (admission.getStatus() != IpdStatus.ADMITTED) {
            throw BusinessException.conflict("This patient has already been discharged");
        }
        if (dto.getDischargedAt().isBefore(admission.getAdmittedAt())) {
            throw BusinessException.badRequest("Discharge time cannot be before the admission time");
        }
    }

    private IpdBedStay findOpenStay(Long admissionId) {
        return stayRepository.findFirstByAdmissionIdAndEndedAtIsNullAndDeletedFalse(admissionId)
                .orElseThrow(() -> BusinessException.conflict("No active bed stay found for admission " + admissionId));
    }

    /** Closes the active bed segment before opening the next one so uq_ipd_bed_stays_open is preserved. */
    private void rotateBed(IpdAdmission admission, IpdBedStay currentStay, Long targetBedId, LocalDateTime at, String note) {
        currentStay.setEndedAt(at);
        stayRepository.saveAndFlush(currentStay);
        admission.getBed().setStatus(BedStatus.AVAILABLE);
        Bed newBed = occupy(targetBedId);
        admission.setBed(newBed);
        stayRepository.saveAndFlush(IpdBedStay.start(admission, newBed, at, note));
    }

    private IpdAdmissionDto toDetailedDto(IpdAdmission admission) {
        return enrichDtos(List.of(admission)).get(0);
    }

    private BigDecimal sumCompletedPayments(Long admissionId) {
        return transactionRepository
                .findByAdmissionIdAndStatusAndDeletedFalseOrderByPaidAtDescIdDesc(admissionId, TransactionStatus.COMPLETED)
                .stream()
                .map(PaymentTransaction::getAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private List<IpdAdmissionDto> enrichDtos(List<IpdAdmission> admissions) {
        if (admissions.isEmpty()) {
            return List.of();
        }
        List<Long> ids = admissions.stream().map(IpdAdmission::getId).toList();
        Map<Long, List<IpdBedStay>> staysByAdmission = stayRepository
                .findByAdmissionIdInAndDeletedFalseOrderByStartedAtAscIdAsc(ids).stream()
                .collect(Collectors.groupingBy(stay -> stay.getAdmission().getId()));
        Map<Long, List<IpdCharge>> chargesByAdmission = chargeRepository
                .findByAdmissionIdInAndDeletedFalseOrderByChargeDateDescIdDesc(ids).stream()
                .collect(Collectors.groupingBy(charge -> charge.getAdmission().getId()));
        Map<Long, List<PaymentTransaction>> paymentsByAdmission = transactionRepository
                .findByAdmissionIdInAndStatusAndDeletedFalseOrderByPaidAtDescIdDesc(ids, TransactionStatus.COMPLETED).stream()
                .collect(Collectors.groupingBy(txn -> txn.getAdmission().getId()));
        return admissions.stream()
                .map(admission -> toDtoWithDetails(
                        admission,
                        staysByAdmission.getOrDefault(admission.getId(), List.of()),
                        chargesByAdmission.getOrDefault(admission.getId(), List.of()),
                        paymentsByAdmission.getOrDefault(admission.getId(), List.of())))
                .toList();
    }

    private IpdAdmissionDto toDtoWithDetails(IpdAdmission admission, List<IpdBedStay> stays, List<IpdCharge> charges,
                                             List<PaymentTransaction> payments) {
        IpdAdmissionDto dto = mapper.toDto(admission);
        List<IpdStayDto> stayDtos = buildStayDtos(admission, stays);
        dto.setStays(stayDtos);
        List<IpdChargeDto> chargeDtos = charges.stream().map(IpdBillingService::toDto).toList();
        dto.setCharges(chargeDtos);
        List<PaymentTransactionDto> paymentDtos = payments.stream().map(PaymentTransactionService::toDto).toList();
        dto.setPayments(paymentDtos);

        if (admission.getStatus() == IpdStatus.DISCHARGED) {
            BigDecimal roomTotal = admission.getRoomChargesTotal();
            BigDecimal serviceTotal = admission.getServiceChargesTotal();
            BigDecimal subtotal = roomTotal.add(serviceTotal);
            dto.setRoomChargesTotal(roomTotal);
            dto.setServiceChargesTotal(serviceTotal);
            dto.setSubtotalAmount(subtotal);
            dto.setDiscountAmount(admission.getDiscountAmount());
            dto.setDiscountReason(admission.getDiscountReason());
            dto.setNetPayableAmount(admission.getNetPayableAmount());
            dto.setPaidAmount(admission.getPaidAmount());
            dto.setBalanceDue(BigDecimal.ZERO);
            dto.setPaymentStatus(admission.getPaymentStatus());
            dto.setPaymentMethod(admission.getPaymentMethod());
            dto.setPaymentReference(admission.getPaymentReference());
            dto.setEstimatedCharges(admission.getNetPayableAmount());
        } else {
            BigDecimal roomTotal = stayDtos.isEmpty()
                    ? admission.estimatedCharges()
                    : stayDtos.stream().map(IpdStayDto::getAmount).reduce(BigDecimal.ZERO, BigDecimal::add);
            BigDecimal serviceTotal = chargeDtos.stream().map(IpdChargeDto::getTotalAmount).reduce(BigDecimal.ZERO, BigDecimal::add);
            BigDecimal subtotal = roomTotal.add(serviceTotal);
            BigDecimal paidSoFar = paymentDtos.stream().map(PaymentTransactionDto::getAmount).reduce(BigDecimal.ZERO, BigDecimal::add);
            BigDecimal balanceDue = subtotal.subtract(paidSoFar).max(BigDecimal.ZERO);
            dto.setRoomChargesTotal(roomTotal);
            dto.setServiceChargesTotal(serviceTotal);
            dto.setSubtotalAmount(subtotal);
            dto.setDiscountAmount(BigDecimal.ZERO);
            dto.setNetPayableAmount(subtotal);
            dto.setPaidAmount(paidSoFar);
            dto.setBalanceDue(balanceDue);
            dto.setPaymentStatus(PaymentStatus.UNBILLED);
            dto.setEstimatedCharges(subtotal);
        }
        return dto;
    }

    public static BigDecimal calculateRoomTotal(IpdAdmission admission, List<IpdBedStay> stays) {
        List<IpdStayDto> stayDtos = buildStayDtos(admission, stays);
        return stayDtos.isEmpty()
                ? admission.estimatedCharges()
                : stayDtos.stream().map(IpdStayDto::getAmount).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    /**
     * Charges one room per calendar day across sequential segments (transfer day belongs to the new bed).
     * Only when the entire admission falls on a single calendar day is the final segment given 1 day.
     */
    public static List<IpdStayDto> buildStayDtos(IpdAdmission admission, List<IpdBedStay> stays) {
        if (stays.isEmpty()) {
            return List.of();
        }
        LocalDateTime admissionEnd = admission.getDischargedAt() != null ? admission.getDischargedAt() : LocalDateTime.now();
        long[] rawDays = new long[stays.size()];
        long sumRaw = 0;
        for (int i = 0; i < stays.size(); i++) {
            IpdBedStay stay = stays.get(i);
            LocalDateTime end = stay.getEndedAt() != null ? stay.getEndedAt() : admissionEnd;
            long d = stay.getStartedAt() == null ? 0
                    : Math.max(0L, ChronoUnit.DAYS.between(stay.getStartedAt().toLocalDate(), end.toLocalDate()));
            rawDays[i] = d;
            sumRaw += d;
        }
        if (sumRaw == 0) {
            rawDays[stays.size() - 1] = 1;
        }
        List<IpdStayDto> result = new ArrayList<>(stays.size());
        for (int i = 0; i < stays.size(); i++) {
            IpdBedStay stay = stays.get(i);
            IpdStayDto item = new IpdStayDto();
            item.setId(stay.getId());
            item.setBedId(stay.getBed().getId());
            item.setRoomNumber(stay.getRoomNumber());
            item.setRoomType(stay.getRoomType());
            item.setBedNumber(stay.getBedNumber());
            item.setDailyRate(stay.getDailyRate());
            item.setStartedAt(stay.getStartedAt());
            item.setEndedAt(stay.getEndedAt());
            item.setTransferNote(stay.getTransferNote());
            item.setDays(rawDays[i]);
            item.setAmount(stay.getDailyRate().multiply(BigDecimal.valueOf(rawDays[i])));
            item.setCurrent(stay.getEndedAt() == null);
            result.add(item);
        }
        return result;
    }

    private static String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    /** Marks a bed occupied for an admission; only available or reserved beds in active rooms can be used. */
    private Bed occupy(Long bedId) {
        Bed bed = findBed(bedId);
        if (!bed.getStatus().isAssignable() || !bed.getRoom().isActive()) {
            throw BusinessException.conflict("Bed " + bedLabel(bed) + " is not available");
        }
        bed.setStatus(BedStatus.OCCUPIED);
        return bed;
    }

    private Map<String, Map<String, Long>> breakdown(Specification<IpdAdmission> spec) {
        Map<String, Map<String, Long>> breakdown = new LinkedHashMap<>();
        breakdown.put("roomType", reportQueries.countBy(IpdAdmission.class, spec, "bed.room.roomType"));
        breakdown.put("dischargeCondition", reportQueries.countBy(IpdAdmission.class,
                Specs.all(spec, Specs.eq("status", IpdStatus.DISCHARGED)), "dischargeCondition"));
        return breakdown;
    }

    /** Finalized/estimated net payable charges, collected revenue, and average stay across the filtered admissions. */
    private Map<String, BigDecimal> amounts(List<IpdAdmission> admissions) {
        List<IpdAdmissionDto> dtos = enrichDtos(admissions);
        BigDecimal charges = dtos.stream().map(IpdAdmissionDto::getNetPayableAmount).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal collected = dtos.stream()
                .filter(d -> d.getPaymentStatus() == PaymentStatus.PAID)
                .map(IpdAdmissionDto::getPaidAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        long days = admissions.stream().mapToLong(IpdAdmission::stayDays).sum();
        BigDecimal average = admissions.isEmpty() ? BigDecimal.ZERO
                : BigDecimal.valueOf(days).divide(BigDecimal.valueOf(admissions.size()), 1, RoundingMode.HALF_UP);
        Map<String, BigDecimal> amounts = new LinkedHashMap<>();
        amounts.put("estimatedCharges", charges);
        amounts.put("collectedTotal", collected);
        amounts.put("averageStayDays", average);
        return amounts;
    }

    private IpdAdmission saveAndLog(IpdAdmission admission, String action, String description) {
        IpdAdmission saved = crud.save(admissionRepository, admission);
        activityService.log(TYPE, saved.getId(), saved.getPatient().getId(), action, description);
        return saved;
    }

    // ---- room & bed helpers ------------------------------------------------------------------------

    private Bed findBed(Long id) {
        return crud.find(bedRepository, id, "Bed");
    }

    private Specification<Room> roomSpec(SearchFilter filter) {
        Boolean active = filter.getStatus() == null ? null : "ACTIVE".equalsIgnoreCase(filter.getStatus());
        return Specs.all(
                Specs.containsAny(filter.getSearch(), "roomNumber", "floor"),
                Specs.eq("roomType", Enums.parse(RoomType.class, filter.getType())),
                Specs.eq("active", active));
    }

    private Specification<Bed> bedSpec(SearchFilter filter) {
        return Specs.all(
                Specs.eq("room.deleted", false),
                Specs.eq("status", Enums.parse(BedStatus.class, filter.getStatus())),
                Specs.eq("room.id", filter.getRoomId()),
                Specs.eq("room.roomType", Enums.parse(RoomType.class, filter.getType())));
    }

    private Bed addBed(Room room, String bedNumber) {
        Bed bed = new Bed();
        bed.setRoom(room);
        bed.setBedNumber(bedNumber);
        room.getBeds().add(bed);
        return saveBed(bed, "Bed " + bedNumber + " added to room " + room.getRoomNumber());
    }

    private Bed saveBed(Bed bed, String description) {
        Bed saved = crud.save(bedRepository, bed);
        logSettings("BED", saved.getId(), description);
        return saved;
    }

    /** Fills current patient details for occupied beds (bed board and room list). */
    private void attachOccupants(List<BedDto> beds) {
        Map<Long, IpdAdmission> byBed = admissionRepository.findByStatusAndDeletedFalse(IpdStatus.ADMITTED).stream()
                .collect(Collectors.toMap(admission -> admission.getBed().getId(), Function.identity()));
        beds.stream().filter(bed -> byBed.containsKey(bed.getId())).forEach(bed -> {
            IpdAdmission admission = byBed.get(bed.getId());
            bed.setCurrentIpdId(admission.getId());
            bed.setCurrentIpdCode(admission.getIpdCode());
            bed.setCurrentPatientName(admission.getPatient().getFullName());
        });
    }

    private void logSettings(String type, Long id, String description) {
        activityService.log(type, id, null, "UPDATED", description);
    }

    private void syncAppointmentsOnAdmit(IpdAdmission saved) {
        List<Appointment> scheduled = appointmentRepository.findByPatientIdAndStatusAndDeletedFalse(
                saved.getPatient().getId(), AppointmentStatus.SCHEDULED);
        for (Appointment appt : scheduled) {
            appt.setStatus(AppointmentStatus.ADMITTED);
            appt.setPriorityStatus(null);
            appt.setPriorityRequestedAt(null);
            appointmentRepository.save(appt);
            activityService.log("APPOINTMENT", appt.getId(), saved.getPatient().getId(), "STATUS_CHANGED",
                    "Appointment " + appt.getAppointmentCode() + " (token " + appt.getTokenNumber()
                            + ") marked admitted (" + saved.getIpdCode() + ")");
        }
    }

    private void syncAppointmentsOnDischarge(IpdAdmission saved) {
        List<Appointment> admitted = appointmentRepository.findByPatientIdAndStatusAndDeletedFalse(
                saved.getPatient().getId(), AppointmentStatus.ADMITTED);
        for (Appointment appt : admitted) {
            appt.setStatus(AppointmentStatus.COMPLETED);
            appt.setPriorityStatus(null);
            appt.setPriorityRequestedAt(null);
            appointmentRepository.save(appt);
            activityService.log("APPOINTMENT", appt.getId(), saved.getPatient().getId(), "STATUS_CHANGED",
                    "Appointment " + appt.getAppointmentCode() + " (token " + appt.getTokenNumber()
                            + ") marked completed on IPD discharge (" + saved.getIpdCode() + ")");
        }
    }

    private static String bedLabel(Bed bed) {
        return bed.getBedNumber() + " (Room " + bed.getRoom().getRoomNumber() + ")";
    }
}
