package com.clinic.controller;

import com.clinic.dto.ApiResponse;
import com.clinic.dto.IpdAdmissionDto;
import com.clinic.dto.IpdChargeBatchRequest;
import com.clinic.dto.IpdServiceItemDto;
import com.clinic.dto.PageResponse;
import com.clinic.dto.SearchFilter;
import com.clinic.enums.Module;
import com.clinic.security.ModuleAccess;
import com.clinic.service.IpdBillingService;
import com.clinic.service.IpdService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Master IPD service catalog (Settings) and per-admission services, tests, and extra charges. */
@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
public class IpdBillingController {

    private final IpdBillingService billingService;
    private final IpdService ipdService;

    // ---- Master IPD services (Settings; readable by all logged-in users when billing) ----------

    @GetMapping("/ipd-services")
    @ModuleAccess(value = Module.SETTINGS, readOpen = true)
    public ApiResponse<PageResponse<IpdServiceItemDto>> listServices(SearchFilter filter) {
        return ApiResponse.ok(billingService.listServices(filter));
    }

    @PostMapping("/ipd-services")
    @ResponseStatus(HttpStatus.CREATED)
    @ModuleAccess(Module.SETTINGS)
    public ApiResponse<IpdServiceItemDto> createService(@Valid @RequestBody IpdServiceItemDto dto) {
        return ApiResponse.ok("IPD service saved", billingService.createService(dto));
    }

    @PutMapping("/ipd-services/{id}")
    @ModuleAccess(Module.SETTINGS)
    public ApiResponse<IpdServiceItemDto> updateService(@PathVariable Long id, @Valid @RequestBody IpdServiceItemDto dto) {
        return ApiResponse.ok("IPD service updated", billingService.updateService(id, dto));
    }

    @DeleteMapping("/ipd-services/{id}")
    @ModuleAccess(Module.SETTINGS)
    public ApiResponse<Void> deleteService(@PathVariable Long id) {
        billingService.deleteService(id);
        return ApiResponse.ok("IPD service removed", null);
    }

    // ---- Per-admission charges ------------------------------------------------------------------

    @PostMapping("/ipd/{id}/charges/batch")
    @ModuleAccess(Module.IPD)
    public ApiResponse<IpdAdmissionDto> addChargesBatch(@PathVariable Long id, @Valid @RequestBody IpdChargeBatchRequest request) {
        billingService.addChargesBatch(id, request);
        return ApiResponse.ok("Charges added", ipdService.get(id));
    }

    @DeleteMapping("/ipd/{id}/charges/{chargeId}")
    @ModuleAccess(Module.IPD)
    public ApiResponse<IpdAdmissionDto> removeCharge(@PathVariable Long id, @PathVariable Long chargeId) {
        billingService.removeCharge(id, chargeId);
        return ApiResponse.ok("Charge removed", ipdService.get(id));
    }
}
