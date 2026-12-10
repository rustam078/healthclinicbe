package com.clinic;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.test.context.support.WithMockUser;

import java.time.LocalDate;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/** End-to-end business rules through the REST API, signed in as an administrator. */
@WithMockUser(username = "admin", roles = "ADMIN")
class ClinicWorkflowTest extends ApiTestSupport {

    @BeforeEach
    void setUpDoctor() throws Exception {
        ensureDoctor();
    }

    @Test
    void patientValidationDuplicateAndMissingRecords() throws Exception {
        Map<String, Object> patient = Map.of("fullName", "Dup " + unique, "phone", phone(), "gender", "MALE");
        assertThat(post("/api/patients", patient).status()).isEqualTo(201);
        assertThat(post("/api/patients", patient).status()).isEqualTo(409);
        Call invalid = post("/api/patients", Map.of("fullName", "", "phone", "12", "gender", "MALE"));
        assertThat(invalid.status()).isEqualTo(400);
        assertThat(invalid.body().path("errors").has("fullName")).isTrue();
        assertThat(get("/api/patients/999999999").status()).isEqualTo(404);
    }

    @Test
    void bookingRegistersNewPatientAndGivesNextToken() throws Exception {
        Map<String, Object> newPatient = Map.of("fullName", "Baby " + unique, "phone", phone(), "gender", "FEMALE",
                "dateOfBirth", LocalDate.now().minusMonths(5).toString());
        Call first = post("/api/appointments", Map.of("patient", newPatient));
        assertThat(first.status()).isEqualTo(201);
        assertThat(first.data().path("type").asText()).isEqualTo("CONSULTATION");
        assertThat(first.data().path("patientAgeText").asText()).startsWith("5 months");
        Call second = post("/api/appointments", Map.of("patient", Map.of("fullName", "Sibling " + unique, "phone", phone(), "gender", "MALE")));
        assertThat(second.data().path("tokenNumber").asInt()).isEqualTo(first.data().path("tokenNumber").asInt() + 1);

        // Bookings allowed up to end of next month (2 calendar months), rejected beyond that
        LocalDate maxDate = java.time.YearMonth.now().plusMonths(1).atEndOfMonth();
        assertThat(post("/api/appointments", booking(createPatient(), maxDate)).status()).isEqualTo(201);
        assertThat(post("/api/appointments", booking(createPatient(), maxDate.plusDays(1))).status()).isEqualTo(400);
    }

    @Test
    void bookingAcceptsOptionalVitalsAndValidatesRange() throws Exception {
        long patientId = createPatient();
        Call withVitals = post("/api/appointments", Map.of(
                "patientId", patientId,
                "appointmentDate", LocalDate.now().toString(),
                "weightKg", 14.25,
                "temperatureF", 100.4));
        assertThat(withVitals.status()).isEqualTo(201);
        assertThat(withVitals.data().path("weightKg").asDouble()).isEqualTo(14.25);
        assertThat(withVitals.data().path("temperatureF").asDouble()).isEqualTo(100.4);

        Call fetched = get("/api/appointments/" + withVitals.id());
        assertThat(fetched.status()).isEqualTo(200);
        assertThat(fetched.data().path("weightKg").asDouble()).isEqualTo(14.25);
        assertThat(fetched.data().path("temperatureF").asDouble()).isEqualTo(100.4);

        Call invalid = post("/api/appointments", Map.of(
                "patientId", createPatient(),
                "appointmentDate", LocalDate.now().toString(),
                "weightKg", 0,
                "temperatureF", 130.0));
        assertThat(invalid.status()).isEqualTo(400);
        assertThat(invalid.body().path("errors").has("weightKg")).isTrue();
        assertThat(invalid.body().path("errors").has("temperatureF")).isTrue();
    }

    @Test
    void samePatientCannotBeQueuedTwiceOnOneDay() throws Exception {
        long patientId = createPatient();
        assertThat(post("/api/appointments", booking(patientId, LocalDate.now())).status()).isEqualTo(201);
        assertThat(post("/api/appointments", booking(patientId, LocalDate.now())).status()).isEqualTo(409);
    }

    @Test
    void followUpIsFreeWithinValidityDaysOfCompletedConsultation() throws Exception {
        long patientId = createPatient();
        long consultation = post("/api/appointments", booking(patientId, LocalDate.now())).id();
        patch("/api/appointments/" + consultation + "/status", Map.of("status", "COMPLETED"));
        int validity = get("/api/settings").data().path("followUpValidityDays").asInt();
        Call lastFreeDay = get("/api/appointments/preview?patientId=" + patientId + "&date=" + LocalDate.now().plusDays(validity));
        assertThat(lastFreeDay.data().path("type").asText()).isEqualTo("FOLLOW_UP");
        assertThat(lastFreeDay.data().path("fee").asDouble()).isZero();
        Call dayAfter = get("/api/appointments/preview?patientId=" + patientId + "&date=" + LocalDate.now().plusDays(validity + 1));
        assertThat(dayAfter.data().path("type").asText()).isEqualTo("CONSULTATION");
    }

    @Test
    void completedIsFinalAndBookingsCannotBeEdited() throws Exception {
        long id = post("/api/appointments", booking(createPatient(), LocalDate.now())).id();
        String status = "/api/appointments/" + id + "/status";
        assertThat(patch(status, Map.of("status", "COMPLETED")).status()).isEqualTo(200);
        assertThat(patch(status, Map.of("status", "SCHEDULED")).status()).isEqualTo(409);
        assertThat(put("/api/appointments/" + id, booking(createPatient(), LocalDate.now())).status()).isEqualTo(405);
    }

    @Test
    void adminDeleteRemovesScheduledAppointment() throws Exception {
        long id = post("/api/appointments", booking(createPatient(), LocalDate.now())).id();
        Call request = post("/api/appointments/" + id + "/delete-request", null);
        assertThat(request.data().path("status").asText()).isEqualTo("APPROVED");
        assertThat(get("/api/appointments/" + id).status()).isEqualTo(404);
    }

    @Test
    void admissionOccupiesBedAndDischargeFreesIt() throws Exception {
        long patientId = createPatient();
        long bedId = createBed();
        Call admitted = post("/api/ipd", admission(patientId, bedId));
        assertThat(get("/api/beds/" + bedId).data().path("status").asText()).isEqualTo("OCCUPIED");
        assertThat(post("/api/ipd", admission(patientId, createBed())).status()).isEqualTo(409);
        Map<String, Object> discharge = Map.of("dischargedAt", LocalDate.now() + "T09:00:00", "dischargeCondition", "RECOVERED", "dischargeSummary", "Stable");
        assertThat(post("/api/ipd/" + admitted.id() + "/discharge", discharge).status()).isEqualTo(200);
        assertThat(get("/api/beds/" + bedId).data().path("status").asText()).isEqualTo("AVAILABLE");
    }

    @Test
    void admittedPatientCannotBeDeleted() throws Exception {
        long patientId = createPatient();
        post("/api/ipd", admission(patientId, createBed()));
        Call delete = call(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete("/api/patients/" + patientId), null);
        assertThat(delete.status()).isEqualTo(409);
    }

    @Test
    void templateLogoMustFitInsideHeader() throws Exception {
        Call template = get("/api/templates/REPORT");
        Map<String, Object> body = json.convertValue(template.data(), Map.class);
        body.put("logoAreaHeight", 300);
        body.put("headerHeight", 100);
        assertThat(put("/api/templates/REPORT", body).status()).isEqualTo(400);
    }

    @Test
    void dashboardReturnsRealCounts() throws Exception {
        Call dashboard = get("/api/dashboard");
        assertThat(dashboard.status()).isEqualTo(200);
        assertThat(dashboard.data().path("counts").has("PENDING_DELETE_REQUESTS")).isTrue();
        assertThat(dashboard.data().path("beds").has("TOTAL")).isTrue();
    }

    @Test
    void walkInGuestLifecycleSupportsQuickResponsesAndDoesNotRequirePatient() throws Exception {
        String tooLongPurpose = "a".repeat(101);
        assertThat(post("/api/walk-ins", Map.of("guestName", "Visitor " + unique, "purpose", tooLongPurpose)).status()).isEqualTo(400);
        assertThat(post("/api/walk-ins", Map.of("guestName", "Visitor " + unique, "guestPhone", "98765abcde")).status()).isEqualTo(400);
        assertThat(post("/api/walk-ins", Map.of("guestName", "Visitor " + unique, "guestPhone", "+91-9876543210")).status()).isEqualTo(400);

        Call created = post("/api/walk-ins", Map.of("guestName", "Visitor " + unique, "purpose", "Quick query"));
        assertThat(created.status()).isEqualTo(201);
        assertThat(created.data().path("requestCode").asText()).startsWith("WLK-");
        assertThat(created.data().path("status").asText()).isEqualTo("PENDING");
        assertThat(created.data().path("patientId").isMissingNode() || created.data().path("patientId").isNull()).isTrue();

        Call accepted = patch("/api/walk-ins/" + created.id() + "/respond",
                Map.of("status", "ACCEPTED", "responseType", "WAIT_30_MIN", "doctorNote", "After current patient"));
        assertThat(accepted.status()).isEqualTo(200);
        assertThat(accepted.data().path("status").asText()).isEqualTo("ACCEPTED");
        assertThat(accepted.data().path("estimatedWaitMinutes").asInt()).isEqualTo(30);
        assertThat(accepted.data().path("expectedAt").asText()).isNotBlank();
        assertThat(accepted.data().path("acceptedAt").asText()).isNotBlank();

        Call noted = patch("/api/walk-ins/" + created.id() + "/note", Map.of("note", "Prescribed cough syrup"));
        assertThat(noted.status()).isEqualTo(200);
        assertThat(noted.data().path("doctorNote").asText()).isEqualTo("Prescribed cough syrup");

        // Once accepted: cannot re-respond, cancel, or skip check-in; doctor checks in then marks COMPLETED
        assertThat(patch("/api/walk-ins/" + created.id() + "/respond",
                Map.of("status", "ACCEPTED", "responseType", "IMMEDIATE")).status()).isEqualTo(409);
        assertThat(patch("/api/walk-ins/" + created.id() + "/status", Map.of("status", "CANCELLED")).status()).isEqualTo(409);
        assertThat(patch("/api/walk-ins/" + created.id() + "/status", Map.of("status", "COMPLETED")).status()).isEqualTo(409);

        Call checkedIn = patch("/api/walk-ins/" + created.id() + "/status", Map.of("status", "CHECKED_IN"));
        assertThat(checkedIn.status()).isEqualTo(200);
        assertThat(checkedIn.data().path("status").asText()).isEqualTo("CHECKED_IN");
        assertThat(checkedIn.data().path("checkedInAt").asText()).isNotBlank();

        Call completed = patch("/api/walk-ins/" + created.id() + "/status", Map.of("status", "COMPLETED"));
        assertThat(completed.status()).isEqualTo(200);
        assertThat(completed.data().path("status").asText()).isEqualTo("COMPLETED");
        assertThat(completed.data().path("completedAt").asText()).isNotBlank();
        assertThat(completed.data().path("doctorNote").asText()).isEqualTo("Prescribed cough syrup");
        assertThat(patch("/api/walk-ins/" + created.id() + "/note", Map.of("note", "Late edit")).status()).isEqualTo(409);
        assertThat(patch("/api/walk-ins/" + created.id() + "/respond",
                Map.of("status", "ACCEPTED", "responseType", "IMMEDIATE")).status()).isEqualTo(409);

        // Immediate response auto-checks in
        Call immediateGuest = post("/api/walk-ins", Map.of("guestName", "Immediate Guest"));
        Call immediateResp = patch("/api/walk-ins/" + immediateGuest.id() + "/respond",
                Map.of("status", "ACCEPTED", "responseType", "IMMEDIATE"));
        assertThat(immediateResp.status()).isEqualTo(200);
        assertThat(immediateResp.data().path("status").asText()).isEqualTo("CHECKED_IN");
        assertThat(immediateResp.data().path("checkedInAt").asText()).isNotBlank();

        // Staff can cancel while PENDING
        Call pendingToCancel = post("/api/walk-ins", Map.of("guestName", "Cancel Guest"));
        assertThat(patch("/api/walk-ins/" + pendingToCancel.id() + "/status", Map.of("status", "CANCELLED")).status()).isEqualTo(200);

        // Past date/time cannot be set
        long patientId = createPatient();
        Call linked = post("/api/walk-ins", Map.of("guestName", "Linked Guest", "patientId", patientId));
        assertThat(linked.status()).isEqualTo(201);
        assertThat(linked.data().path("patientId").asLong()).isEqualTo(patientId);
        java.time.LocalTime now = java.time.LocalTime.now();
        if (now.isAfter(java.time.LocalTime.of(0, 5))) {
            assertThat(patch("/api/walk-ins/" + linked.id() + "/respond",
                    Map.of("status", "ACCEPTED", "responseType", "CUSTOM",
                            "expectedDate", LocalDate.now().toString(),
                            "expectedTime", now.minusMinutes(5).withSecond(0).withNano(0).toString())).status()).isEqualTo(400);
        }
        Call tomorrow = patch("/api/walk-ins/" + linked.id() + "/respond",
                Map.of("status", "DEFERRED", "responseType", "TOMORROW", "expectedTime", "15:00"));
        assertThat(tomorrow.status()).isEqualTo(200);
        assertThat(tomorrow.data().path("expectedDate").asText()).isEqualTo(LocalDate.now().plusDays(1).toString());
        assertThat(tomorrow.data().path("expectedAt").asText()).contains("15:00");

        // Walk-in table list orders PENDING -> CHECKED_IN/ACCEPTED -> DEFERRED -> COMPLETED -> CANCELLED, createdAt desc within each
        Call pendingFirst = post("/api/walk-ins", Map.of("guestName", "Pending First", "guestPhone", "9111222333"));
        Call pendingSecond = post("/api/walk-ins", Map.of("guestName", "Pending Second"));
        Call list = get("/api/walk-ins?size=500&sort=guestName,asc");
        assertThat(list.status()).isEqualTo(200);
        var ids = new java.util.ArrayList<Long>();
        list.data().path("content").forEach(node -> ids.add(node.path("id").asLong()));
        assertThat(ids).containsSubsequence(pendingSecond.id(), pendingFirst.id(), immediateGuest.id(), linked.id(), created.id(), pendingToCancel.id());

        // Search works for unlinked walk-ins (patient == null) by name, mobile, and request code, plus linked patient code
        assertThat(get("/api/walk-ins?search=Pending First").data().path("content").toString()).contains("Pending First");
        assertThat(get("/api/walk-ins?search=9111222333").data().path("content").toString()).contains("Pending First");
        String code = pendingFirst.data().path("requestCode").asText();
        assertThat(get("/api/walk-ins?search=" + code).data().path("content").toString()).contains(code);
        String patCode = linked.data().path("patientCode").asText();
        assertThat(get("/api/walk-ins?search=" + patCode).data().path("content").toString()).contains("Linked Guest");
    }

    @Test
    void priorityMovesAcknowledgedPatientAheadWithoutChangingTokenAndClearsOnComplete() throws Exception {
        LocalDate futureDay = LocalDate.now().plusDays(1 + Math.abs(unique.hashCode() % 28));
        long first = post("/api/appointments", booking(createPatient(), futureDay)).id();
        long second = post("/api/appointments", booking(createPatient(), futureDay)).id();
        Call thirdCall = post("/api/appointments", booking(createPatient(), futureDay));
        long third = thirdCall.id();
        int thirdOriginalToken = thirdCall.data().path("tokenNumber").asInt();

        Call requested = post("/api/appointments/" + third + "/priority", null);
        assertThat(requested.status()).isEqualTo(200);
        assertThat(requested.data().path("priorityStatus").asText()).isEqualTo("REQUESTED");
        assertThat(post("/api/appointments/" + third + "/priority", null).status()).isEqualTo(409);

        Call ack = patch("/api/appointments/" + third + "/priority/acknowledge", null);
        assertThat(ack.status()).isEqualTo(200);
        assertThat(ack.data().path("priorityStatus").asText()).isEqualTo("ACKNOWLEDGED");
        assertThat(ack.data().path("tokenNumber").asInt()).isEqualTo(thirdOriginalToken);

        Call queue = get("/api/appointments?size=500&from=" + futureDay + "&to=" + futureDay);
        var ids = new java.util.ArrayList<Long>();
        queue.data().path("content").forEach(node -> ids.add(node.path("id").asLong()));
        assertThat(ids).containsSubsequence(third, first, second);

        Call completed = patch("/api/appointments/" + third + "/status", Map.of("status", "COMPLETED"));
        assertThat(completed.status()).isEqualTo(200);
        assertThat(completed.data().path("priorityStatus").isMissingNode() || completed.data().path("priorityStatus").isNull()).isTrue();
        assertThat(post("/api/appointments/" + third + "/priority", null).status()).isEqualTo(409);

        assertThat(post("/api/appointments/" + second + "/priority", null).status()).isEqualTo(200);
        Call cancelled = call(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete("/api/appointments/" + second + "/priority"), null);
        assertThat(cancelled.status()).isEqualTo(200);
        assertThat(cancelled.data().path("priorityStatus").isMissingNode() || cancelled.data().path("priorityStatus").isNull()).isTrue();
    }

    private Map<String, Object> admission(long patientId, long bedId) {
        return Map.of("patientId", patientId, "bedId", bedId,
                "admittedAt", LocalDate.now().minusDays(1) + "T10:00:00", "reason", "Observation");
    }
}
