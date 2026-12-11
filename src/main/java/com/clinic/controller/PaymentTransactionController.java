package com.clinic.controller;

import com.clinic.dto.ApiResponse;
import com.clinic.dto.PageResponse;
import com.clinic.dto.PaymentTransactionDto;
import com.clinic.dto.RevenueSummaryDto;
import com.clinic.dto.SearchFilter;
import com.clinic.enums.Module;
import com.clinic.security.ModuleAccess;
import com.clinic.service.PaymentTransactionService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Revenue & payment transaction ledger across OPD consultations and IPD admissions. */
@RestController
@RequestMapping("/api/transactions")
@ModuleAccess(Module.REVENUE)
@RequiredArgsConstructor
public class PaymentTransactionController {

    private final PaymentTransactionService service;

    @GetMapping
    public ApiResponse<PageResponse<PaymentTransactionDto>> list(SearchFilter filter) {
        return ApiResponse.ok(service.page(filter));
    }

    @GetMapping("/summary")
    public ApiResponse<RevenueSummaryDto> summary(SearchFilter filter) {
        return ApiResponse.ok(service.summary(filter));
    }
}
