package com.clinic.service;

import com.clinic.dto.AppointmentDto;
import com.clinic.dto.DashboardDto;
import com.clinic.dto.DashboardDto.RevenueOverview;
import com.clinic.dto.IpdAdmissionDto;
import com.clinic.dto.PatientDto;
import com.clinic.dto.RevenueSummaryDto;
import com.clinic.dto.SearchFilter;
import com.clinic.dto.WalkInRequestDto;
import com.clinic.entity.Appointment;
import com.clinic.entity.AppointmentDeleteRequest;
import com.clinic.entity.Bed;
import com.clinic.entity.IpdAdmission;
import com.clinic.entity.Patient;
import com.clinic.entity.WalkInRequest;
import com.clinic.enums.Access;
import com.clinic.enums.Action;
import com.clinic.enums.AppointmentStatus;
import com.clinic.enums.DeleteRequestStatus;
import com.clinic.enums.IpdStatus;
import com.clinic.enums.Module;
import com.clinic.enums.PriorityStatus;
import com.clinic.enums.WalkInStatus;
import com.clinic.repository.AppointmentRepository;
import com.clinic.repository.DeleteRequestRepository;
import com.clinic.repository.IpdAdmissionRepository;
import com.clinic.repository.PatientRepository;
import com.clinic.repository.ReportQueries;
import com.clinic.repository.Specs;
import com.clinic.repository.WalkInRequestRepository;
import com.clinic.security.AccessGuard;

import lombok.RequiredArgsConstructor;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Aggregates the overview shown on the Dashboard from the module services and repositories, gated by permissions. */
@Service
@RequiredArgsConstructor
public class DashboardService {

    private static final int LIST_SIZE = 10;
    private static final int DAY_QUEUE_LIMIT = 500;
    private static final Set<WalkInStatus> ACTIVE_WALK_IN = EnumSet.of(
            WalkInStatus.PENDING, WalkInStatus.ACCEPTED, WalkInStatus.CHECKED_IN, WalkInStatus.DEFERRED);

    private final AppointmentRepository appointmentRepository;
    private final DeleteRequestRepository deleteRequestRepository;
    private final IpdAdmissionRepository admissionRepository;
    private final PatientRepository patientRepository;
    private final WalkInRequestRepository walkInRepository;
    private final AppointmentService appointmentService;
    private final WalkInService walkInService;
    private final IpdService ipdService;
    private final PatientService patientService;
    private final PaymentTransactionService transactionService;
    private final ReportQueries reportQueries;
    private final AccessGuard accessGuard;

    @Transactional(readOnly = true)
    public DashboardDto overview(LocalDate from, LocalDate to) {
        LocalDate start = from == null ? LocalDate.now() : from;
        LocalDate end = to == null ? start : to;

        boolean canAppt = accessGuard.hasAccess(Module.APPOINTMENT, Access.READ);
        boolean canIpd = accessGuard.hasAccess(Module.IPD, Access.READ);
        boolean canPatient = accessGuard.hasAccess(Module.PATIENT, Access.READ);
        boolean canRevenue = accessGuard.hasAccess(Module.REVENUE, Access.READ);

        List<AppointmentDto> schedule = canAppt ? todaySchedule() : List.of();
        List<WalkInRequestDto> walkIns = canAppt ? todayWalkIns() : List.of();
        List<IpdAdmissionDto> admitted = (canIpd || canRevenue) ? allAdmitted() : List.of();
        List<PatientDto> patients = canPatient ? recentPatients() : List.of();

        Map<String, Long> counts = buildCounts(start, end, canAppt, canIpd, canPatient, schedule, walkIns, admitted);

        Specification<Appointment> periodAppt = Specs.all(
                Specs.notDeleted(),
                Specs.dateBetween("appointmentDate", start, end),
                withoutPendingDelete());
        Map<String, Long> appointmentStatus = canAppt
                ? reportQueries.countWithTotal(Appointment.class, periodAppt, "status")
                : Map.of();
        Map<String, Long> appointmentType = canAppt
                ? reportQueries.countBy(Appointment.class, periodAppt, "type")
                : Map.of();
        Map<String, Long> appointmentTrend = canAppt
                ? reportQueries.countBy(Appointment.class, periodAppt, "appointmentDate")
                : Map.of();
        Map<String, Long> beds = canIpd ? bedStatus() : Map.of();
        RevenueOverview revenue = canRevenue ? buildRevenue(start, end, admitted) : null;

        return new DashboardDto(
                start,
                end,
                counts,
                appointmentStatus,
                appointmentType,
                appointmentTrend,
                beds,
                revenue,
                schedule,
                walkIns,
                canIpd ? admitted.stream().limit(LIST_SIZE).toList() : List.of(),
                patients);
    }

    private Map<String, Long> buildCounts(
            LocalDate start,
            LocalDate end,
            boolean canAppt,
            boolean canIpd,
            boolean canPatient,
            List<AppointmentDto> schedule,
            List<WalkInRequestDto> walkIns,
            List<IpdAdmissionDto> admitted) {
        Map<String, Long> counts = new LinkedHashMap<>();
        if (canAppt) {
            counts.put("TODAY_APPOINTMENTS", (long) schedule.size());
            counts.put("TODAY_WAITING", schedule.stream().filter(a -> a.getStatus() == AppointmentStatus.SCHEDULED).count());
            counts.put("TODAY_COMPLETED", schedule.stream().filter(a -> a.getStatus() == AppointmentStatus.COMPLETED).count());
            counts.put("TODAY_ADMITTED", schedule.stream().filter(a -> a.getStatus() == AppointmentStatus.ADMITTED).count());
            counts.put("TODAY_NO_SHOW", schedule.stream().filter(a -> a.getStatus() == AppointmentStatus.NO_SHOW).count());
            counts.put("PRIORITY_REQUESTS", schedule.stream()
                    .filter(a -> a.getStatus() == AppointmentStatus.SCHEDULED && a.getPriorityStatus() == PriorityStatus.REQUESTED)
                    .count());
            counts.put("UPCOMING_APPOINTMENTS", appointmentRepository.count(upcomingAppointments()));
            counts.put("PENDING_DELETE_REQUESTS", accessGuard.can(Action.APPOINTMENT_APPROVE_DELETE)
                    ? deleteRequestRepository.countByStatusAndDeletedFalse(DeleteRequestStatus.PENDING) : 0L);
            counts.put("TODAY_WALK_INS_TOTAL", (long) walkIns.size());
            counts.put("TODAY_WALK_INS_ACTIVE", walkIns.stream().filter(w -> ACTIVE_WALK_IN.contains(w.getStatus())).count());
            counts.put("PENDING_WALK_INS", walkIns.stream().filter(w -> w.getStatus() == WalkInStatus.PENDING).count());
            counts.put("WALK_INS_IN_PERIOD", walkInRepository.count(
                    Specs.<WalkInRequest>all(Specs.notDeleted(), Specs.dateBetween("visitDate", start, end))));
        }
        if (canIpd) {
            counts.put("CURRENTLY_ADMITTED", (long) admitted.size());
            counts.put("ADMISSIONS_IN_PERIOD", admissionRepository.count(admissionSpec("admittedAt", start, end)));
            counts.put("DISCHARGES_IN_PERIOD", admissionRepository.count(admissionSpec("dischargedAt", start, end)));
        }
        if (canPatient) {
            counts.put("NEW_PATIENTS_IN_PERIOD", patientRepository.count(patientSpec(start, end)));
        }
        return counts;
    }

    private RevenueOverview buildRevenue(LocalDate start, LocalDate end, List<IpdAdmissionDto> admitted) {
        SearchFilter filter = new SearchFilter();
        filter.setFrom(start);
        filter.setTo(end);
        RevenueSummaryDto summary = transactionService.summary(filter);
        Map<String, BigDecimal> dailyTrend = transactionService.dailyTrend(start, end);
        BigDecimal balanceDue = admitted.stream()
                .map(IpdAdmissionDto::getBalanceDue)
                .filter(v -> v != null && v.compareTo(BigDecimal.ZERO) > 0)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        return new RevenueOverview(
                summary.totalCollected(),
                summary.transactionCount(),
                summary.bySource(),
                summary.byMethod(),
                dailyTrend,
                balanceDue);
    }

    private Specification<Appointment> withoutPendingDelete() {
        return (root, query, cb) -> {
            var sub = query.subquery(Long.class);
            var request = sub.from(AppointmentDeleteRequest.class);
            sub.select(request.get("id")).where(cb.equal(request.get("appointment"), root),
                    cb.equal(request.get("status"), DeleteRequestStatus.PENDING));
            return cb.not(cb.exists(sub));
        };
    }

    private Specification<Appointment> upcomingAppointments() {
        return Specs.all(
                Specs.notDeleted(),
                Specs.eq("status", AppointmentStatus.SCHEDULED),
                withoutPendingDelete(),
                (root, query, cb) -> cb.greaterThan(root.get("appointmentDate"), LocalDate.now()));
    }

    private Specification<IpdAdmission> admissionSpec(String field, LocalDate start, LocalDate end) {
        return Specs.all(Specs.notDeleted(), Specs.dateTimeBetween(field, start, end));
    }

    private Specification<Patient> patientSpec(LocalDate start, LocalDate end) {
        return Specs.all(Specs.notDeleted(), Specs.dateTimeBetween("createdAt", start, end));
    }

    /** Beds in active, non-deleted rooms, counted by status. */
    private Map<String, Long> bedStatus() {
        Specification<Bed> beds = Specs.all(Specs.notDeleted(), Specs.eq("room.deleted", false), Specs.eq("room.active", true));
        return reportQueries.countWithTotal(Bed.class, beds, "status");
    }

    private List<AppointmentDto> todaySchedule() {
        SearchFilter filter = listFilter(null, DAY_QUEUE_LIMIT);
        filter.setFrom(LocalDate.now());
        filter.setTo(LocalDate.now());
        return appointmentService.page(filter).content();
    }

    private List<WalkInRequestDto> todayWalkIns() {
        SearchFilter filter = listFilter(null, 100);
        filter.setFrom(LocalDate.now());
        filter.setTo(LocalDate.now());
        return walkInService.page(filter).content();
    }

    private List<IpdAdmissionDto> allAdmitted() {
        SearchFilter filter = listFilter("admittedAt,desc", 200);
        filter.setStatus(IpdStatus.ADMITTED.name());
        return ipdService.page(filter).content();
    }

    private List<PatientDto> recentPatients() {
        return patientService.page(listFilter("createdAt,desc", LIST_SIZE)).content();
    }

    private SearchFilter listFilter(String sort, int size) {
        SearchFilter filter = new SearchFilter();
        filter.setSize(size);
        filter.setSort(sort);
        return filter;
    }
}
