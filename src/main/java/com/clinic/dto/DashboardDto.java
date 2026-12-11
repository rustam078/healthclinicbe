package com.clinic.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

/**
 * Clinic overview aggregated cleanly from module data according to the signed-in user's permissions.
 */
public record DashboardDto(
        LocalDate from,
        LocalDate to,
        Map<String, Long> counts,
        Map<String, Long> appointmentStatus,
        Map<String, Long> appointmentType,
        Map<String, Long> appointmentTrend,
        Map<String, Long> beds,
        RevenueOverview revenue,
        List<AppointmentDto> todaySchedule,
        List<WalkInRequestDto> todayWalkIns,
        List<IpdAdmissionDto> currentAdmissions,
        List<PatientDto> recentPatients) {

    public record RevenueOverview(
            BigDecimal totalCollected,
            long transactionCount,
            Map<String, BigDecimal> bySource,
            Map<String, BigDecimal> byMethod,
            Map<String, BigDecimal> dailyTrend,
            BigDecimal ipdBalanceDue) {
    }
}
