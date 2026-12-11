package com.clinic.service;

import com.clinic.dto.IpdChargeBatchRequest;
import com.clinic.dto.IpdChargeDto;
import com.clinic.dto.IpdServiceItemDto;
import com.clinic.dto.PageResponse;
import com.clinic.dto.SearchFilter;
import com.clinic.entity.IpdAdmission;
import com.clinic.entity.IpdCharge;
import com.clinic.entity.IpdServiceItem;
import com.clinic.entity.PaymentTransaction;
import com.clinic.enums.ChargeBillingUnit;
import com.clinic.enums.ChargeCategory;
import com.clinic.enums.IpdStatus;
import com.clinic.enums.TransactionStatus;
import com.clinic.exception.BusinessException;
import com.clinic.repository.IpdAdmissionRepository;
import com.clinic.repository.IpdBedStayRepository;
import com.clinic.repository.IpdChargeRepository;
import com.clinic.repository.IpdServiceItemRepository;
import com.clinic.repository.PaymentTransactionRepository;
import com.clinic.repository.Specs;
import lombok.RequiredArgsConstructor;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

/** Master catalog of billable IPD services and per-admission itemized services, tests, and extra costs. */
@Service
@RequiredArgsConstructor
public class IpdBillingService {

    private static final String TYPE_ADMISSION = "IPD_ADMISSION";
    private static final String TYPE_SERVICE = "IPD_SERVICE";

    private final IpdServiceItemRepository serviceItemRepository;
    private final IpdChargeRepository chargeRepository;
    private final IpdAdmissionRepository admissionRepository;
    private final IpdBedStayRepository stayRepository;
    private final PaymentTransactionRepository transactionRepository;
    private final CrudSupport crud;
    private final ActivityService activityService;

    // ---- Master IPD service catalog (Settings) --------------------------------------------------

    @Transactional(readOnly = true)
    public PageResponse<IpdServiceItemDto> listServices(SearchFilter filter) {
        Boolean active = filter.getStatus() == null ? null : "ACTIVE".equalsIgnoreCase(filter.getStatus());
        Specification<IpdServiceItem> spec = Specs.all(
                Specs.containsAny(filter.getSearch(), "name"),
                Specs.eq("active", active));
        return crud.page(serviceItemRepository, spec, filter.toPageable("name,asc"), IpdBillingService::toDto);
    }

    @Transactional
    public IpdServiceItemDto createService(IpdServiceItemDto dto) {
        String name = dto.getName().trim();
        if (serviceItemRepository.existsByNameIgnoreCaseAndDeletedFalse(name)) {
            throw BusinessException.conflict("IPD service '" + name + "' already exists");
        }
        IpdServiceItem item = new IpdServiceItem();
        applyServiceFields(item, dto, name);
        IpdServiceItem saved = crud.save(serviceItemRepository, item);
        activityService.log(TYPE_SERVICE, saved.getId(), null, "CREATED", "IPD service '" + saved.getName() + "' added");
        return toDto(saved);
    }

    @Transactional
    public IpdServiceItemDto updateService(Long id, IpdServiceItemDto dto) {
        IpdServiceItem item = crud.find(serviceItemRepository, id, "IPD service");
        String name = dto.getName().trim();
        if (serviceItemRepository.existsByNameIgnoreCaseAndDeletedFalseAndIdNot(name, id)) {
            throw BusinessException.conflict("IPD service '" + name + "' already exists");
        }
        applyServiceFields(item, dto, name);
        IpdServiceItem saved = crud.save(serviceItemRepository, item);
        activityService.log(TYPE_SERVICE, saved.getId(), null, "UPDATED", "IPD service '" + saved.getName() + "' updated");
        return toDto(saved);
    }

    @Transactional
    public void deleteService(Long id) {
        IpdServiceItem item = crud.find(serviceItemRepository, id, "IPD service");
        crud.softDelete(serviceItemRepository, item);
        activityService.log(TYPE_SERVICE, id, null, "DELETED", "IPD service '" + item.getName() + "' removed");
    }

    // ---- Per-admission charges (multi-select catalog services & date-wise tests/extras) ---------

    @Transactional
    public void addChargesBatch(Long admissionId, IpdChargeBatchRequest request) {
        IpdAdmission admission = crud.find(admissionRepository, admissionId, "IPD admission");
        if (admission.getStatus() != IpdStatus.ADMITTED) {
            throw BusinessException.conflict("Cannot add charges after a patient has been discharged");
        }
        if (request.getChargeDate().isBefore(admission.getAdmittedAt().toLocalDate())) {
            throw BusinessException.badRequest("Charge date cannot be before admission date");
        }

        List<IpdCharge> created = new ArrayList<>(request.getItems().size());
        for (IpdChargeBatchRequest.Item req : request.getItems()) {
            created.add(buildCharge(admission, request, req));
        }
        chargeRepository.saveAllAndFlush(created);

        String summary = created.stream()
                .map(c -> c.getDescription() + " (" + c.getTotalAmount().stripTrailingZeros().toPlainString() + ")")
                .limit(4)
                .collect(Collectors.joining(", "));
        if (created.size() > 4) {
            summary += " + " + (created.size() - 4) + " more";
        }
        activityService.log(TYPE_ADMISSION, admission.getId(), admission.getPatient().getId(), "CHARGE_ADDED",
                "Added " + created.size() + " charge" + (created.size() == 1 ? "" : "s") + " (" + request.getChargeDate() + "): " + summary);
    }

    @Transactional
    public void removeCharge(Long admissionId, Long chargeId) {
        IpdAdmission admission = crud.find(admissionRepository, admissionId, "IPD admission");
        if (admission.getStatus() != IpdStatus.ADMITTED) {
            throw BusinessException.conflict("Cannot remove charges after a patient has been discharged");
        }
        IpdCharge charge = chargeRepository.findByIdAndAdmissionIdAndDeletedFalse(chargeId, admissionId)
                .orElseThrow(() -> BusinessException.badRequest("Charge item not found for this admission"));

        BigDecimal alreadyPaid = transactionRepository
                .findByAdmissionIdAndStatusAndDeletedFalseOrderByPaidAtDescIdDesc(admissionId, TransactionStatus.COMPLETED)
                .stream().map(PaymentTransaction::getAmount).reduce(BigDecimal.ZERO, BigDecimal::add);
        if (alreadyPaid.compareTo(BigDecimal.ZERO) > 0) {
            BigDecimal roomTotal = IpdService.calculateRoomTotal(
                    admission, stayRepository.findByAdmissionIdAndDeletedFalseOrderByStartedAtAscIdAsc(admissionId));
            BigDecimal remainingCharges = chargeRepository
                    .findByAdmissionIdAndDeletedFalseOrderByChargeDateDescIdDesc(admissionId).stream()
                    .filter(c -> !c.getId().equals(chargeId))
                    .map(IpdCharge::getTotalAmount)
                    .reduce(BigDecimal.ZERO, BigDecimal::add);
            if (roomTotal.add(remainingCharges).compareTo(alreadyPaid) < 0) {
                throw BusinessException.conflict("Cannot remove charge because "
                        + alreadyPaid.stripTrailingZeros().toPlainString() + " has already been paid against this admission");
            }
        }

        crud.softDelete(chargeRepository, charge);
        activityService.log(TYPE_ADMISSION, admission.getId(), admission.getPatient().getId(), "CHARGE_REMOVED",
                "Removed charge: " + charge.getDescription() + " (" + charge.getTotalAmount().stripTrailingZeros().toPlainString() + ")");
    }

    public static IpdChargeDto toDto(IpdCharge charge) {
        IpdChargeDto dto = new IpdChargeDto();
        dto.setId(charge.getId());
        dto.setAdmissionId(charge.getAdmission().getId());
        dto.setServiceItemId(charge.getServiceItem() == null ? null : charge.getServiceItem().getId());
        dto.setChargeDate(charge.getChargeDate());
        dto.setDescription(charge.getDescription());
        dto.setCategory(charge.getCategory());
        dto.setBillingUnit(charge.getBillingUnit());
        dto.setQuantity(charge.getQuantity());
        dto.setUnitPrice(charge.getUnitPrice());
        dto.setTotalAmount(charge.getTotalAmount());
        dto.setNotes(charge.getNotes());
        dto.setCreatedAt(charge.getCreatedAt());
        dto.setUpdatedAt(charge.getUpdatedAt());
        dto.setCreatedBy(charge.getCreatedBy());
        dto.setUpdatedBy(charge.getUpdatedBy());
        return dto;
    }

    public static IpdServiceItemDto toDto(IpdServiceItem item) {
        IpdServiceItemDto dto = new IpdServiceItemDto();
        dto.setId(item.getId());
        dto.setName(item.getName());
        dto.setCategory(item.getCategory());
        dto.setBillingUnit(item.getBillingUnit());
        dto.setUnitPrice(item.getUnitPrice());
        dto.setActive(item.isActive());
        dto.setCreatedAt(item.getCreatedAt());
        dto.setUpdatedAt(item.getUpdatedAt());
        dto.setCreatedBy(item.getCreatedBy());
        dto.setUpdatedBy(item.getUpdatedBy());
        return dto;
    }

    private IpdCharge buildCharge(IpdAdmission admission, IpdChargeBatchRequest request, IpdChargeBatchRequest.Item req) {
        IpdCharge charge = new IpdCharge();
        charge.setAdmission(admission);
        charge.setChargeDate(request.getChargeDate());
        charge.setNotes(trimToNull(req.getNotes()));

        if (req.getServiceItemId() != null) {
            IpdServiceItem item = crud.find(serviceItemRepository, req.getServiceItemId(), "IPD service");
            if (!item.isActive()) {
                throw BusinessException.badRequest("Service '" + item.getName() + "' is inactive");
            }
            charge.setServiceItem(item);
            charge.setDescription(req.getDescription() != null && !req.getDescription().isBlank() ? req.getDescription().trim() : item.getName());
            charge.setCategory(item.getCategory());
            charge.setBillingUnit(item.getBillingUnit());
            charge.setUnitPrice(item.getUnitPrice());
        } else {
            if (req.getDescription() == null || req.getDescription().isBlank()) {
                throw BusinessException.badRequest("Description is required for custom charges and tests");
            }
            if (req.getUnitPrice() == null) {
                throw BusinessException.badRequest("Price is required for '" + req.getDescription().trim() + "'");
            }
            charge.setDescription(req.getDescription().trim());
            charge.setCategory(req.getCategory() == null ? ChargeCategory.TEST : req.getCategory());
            charge.setBillingUnit(req.getBillingUnit() == null ? ChargeBillingUnit.FIXED : req.getBillingUnit());
            charge.setUnitPrice(req.getUnitPrice());
        }
        BigDecimal qty = charge.getBillingUnit() == ChargeBillingUnit.FIXED
                ? BigDecimal.ONE
                : (req.getQuantity() == null ? BigDecimal.ONE : req.getQuantity());
        charge.setQuantity(qty);
        charge.setTotalAmount(charge.getUnitPrice().multiply(qty).setScale(2, RoundingMode.HALF_UP));
        return charge;
    }

    private static void applyServiceFields(IpdServiceItem item, IpdServiceItemDto dto, String name) {
        item.setName(name);
        item.setCategory(dto.getCategory() == null ? ChargeCategory.SERVICE : dto.getCategory());
        item.setBillingUnit(dto.getBillingUnit() == null ? ChargeBillingUnit.PER_HOUR : dto.getBillingUnit());
        item.setUnitPrice(dto.getUnitPrice());
        item.setActive(dto.getActive() == null || dto.getActive());
    }

    private static String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
