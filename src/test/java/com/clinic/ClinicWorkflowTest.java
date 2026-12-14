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
        Map<String, Object> patient = Map.of(
                "fullName", "Dup " + unique,
                "phone", phone(),
                "gender", "MALE",
                "dateOfBirth", LocalDate.now().minusYears(3).toString(),
                "emergencyContactName", "Parent " + unique,
                "address", "Street 12, City");
        assertThat(post("/api/patients", patient).status()).isEqualTo(201);
        assertThat(post("/api/patients", patient).status()).isEqualTo(409);
        Call invalid = post("/api/patients", Map.of("fullName", "", "phone", "12", "gender", "MALE"));
        assertThat(invalid.status()).isEqualTo(400);
        assertThat(invalid.body().path("errors").has("fullName")).isTrue();
        assertThat(invalid.body().path("errors").has("dateOfBirth")).isTrue();
        assertThat(invalid.body().path("errors").has("emergencyContactName")).isTrue();
        assertThat(invalid.body().path("errors").has("address")).isTrue();
        assertThat(get("/api/patients/999999999").status()).isEqualTo(404);
    }

    @Test
    void bookingRegistersNewPatientAndGivesNextToken() throws Exception {
        Map<String, Object> newPatient = Map.of("fullName", "Baby " + unique, "phone", phone(), "gender", "FEMALE",
                "dateOfBirth", LocalDate.now().minusMonths(5).toString(),
                "emergencyContactName", "Father " + unique, "address", "12 MG Road");
        Call first = post("/api/appointments", Map.of("patient", newPatient));
        assertThat(first.status()).isEqualTo(201);
        assertThat(first.data().path("type").asText()).isEqualTo("CONSULTATION");
        assertThat(first.data().path("patientAgeText").asText()).startsWith("5 months");
        assertThat(first.data().path("patientEmergencyContactName").asText()).isEqualTo("Father " + unique);
        assertThat(first.data().path("patientAddress").asText()).isEqualTo("12 MG Road");
        Call second = post("/api/appointments", Map.of("patient", Map.of(
                "fullName", "Sibling " + unique, "phone", phone(), "gender", "MALE",
                "emergencyContactName", "Mother " + unique, "address", "12 MG Road")));
        assertThat(second.data().path("tokenNumber").asInt()).isEqualTo(first.data().path("tokenNumber").asInt() + 1);

        // Parent name and address (<= 50 chars) are required on appointment booking
        assertThat(post("/api/appointments", Map.of("patient", Map.of(
                "fullName", "No Parent " + unique, "phone", phone(), "gender", "MALE", "address", "12 MG Road"))).status()).isEqualTo(400);
        assertThat(post("/api/appointments", Map.of("patient", Map.of(
                "fullName", "No Address " + unique, "phone", phone(), "gender", "MALE", "emergencyContactName", "Parent"))).status()).isEqualTo(400);
        assertThat(post("/api/appointments", Map.of("patient", Map.of(
                "fullName", "Long Address " + unique, "phone", phone(), "gender", "MALE",
                "emergencyContactName", "Parent", "address", "A".repeat(51)))).status()).isEqualTo(400);

        // Existing non-blank patient fields cannot be edited while booking, while missing fields can be filled
        Call missingDobAppt = post("/api/appointments", Map.of("patient", Map.of(
                "fullName", "Missing Dob " + unique, "phone", phone(), "gender", "MALE",
                "emergencyContactName", "Parent " + unique, "address", "12 MG Road")));
        assertThat(missingDobAppt.status()).isEqualTo(201);
        long existingPatientId = missingDobAppt.data().path("patientId").asLong();
        assertThat(patch("/api/appointments/" + missingDobAppt.id() + "/status", Map.of("status", "COMPLETED")).status()).isEqualTo(200);

        var existingPatient = get("/api/patients/" + existingPatientId).data();
        assertThat(post("/api/appointments", Map.of(
                "patientId", existingPatientId,
                "appointmentDate", LocalDate.now().toString(),
                "patient", Map.of(
                        "fullName", "Tampered Name",
                        "phone", existingPatient.path("phone").asText(),
                        "gender", "MALE",
                        "emergencyContactName", "Parent " + unique,
                        "address", "12 MG Road"))).status()).isEqualTo(400);

        String dob = LocalDate.now().minusMonths(11).minusDays(14).toString();
        assertThat(post("/api/appointments", Map.of(
                "patientId", existingPatientId,
                "appointmentDate", LocalDate.now().toString(),
                "patient", Map.of(
                        "fullName", existingPatient.path("fullName").asText(),
                        "phone", existingPatient.path("phone").asText(),
                        "gender", "MALE",
                        "dateOfBirth", dob,
                        "emergencyContactName", "Parent " + unique,
                        "address", "12 MG Road"))).status()).isEqualTo(201);
        assertThat(get("/api/patients/" + existingPatientId).data().path("dateOfBirth").asText()).isEqualTo(dob);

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
        int validity = get("/api/doctors/clinic").data().path("followUpValidityDays").asInt();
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
        LocalDate today = LocalDate.now();
        Call dashboard = get("/api/dashboard?from=" + today.minusDays(7) + "&to=" + today);
        assertThat(dashboard.status()).isEqualTo(200);
        assertThat(dashboard.data().path("counts").has("PENDING_DELETE_REQUESTS")).isTrue();
        assertThat(dashboard.data().path("counts").has("WALK_INS_IN_PERIOD")).isTrue();
        assertThat(dashboard.data().path("counts").has("NEW_PATIENTS_IN_PERIOD")).isTrue();
        assertThat(dashboard.data().path("beds").has("TOTAL")).isTrue();
        assertThat(dashboard.data().has("appointmentType")).isTrue();
        assertThat(dashboard.data().has("todayWalkIns")).isTrue();
        assertThat(dashboard.data().path("revenue").has("totalCollected")).isTrue();
        assertThat(dashboard.data().path("revenue").has("dailyTrend")).isTrue();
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

    @Test
    void bedTransferTracksStaySegmentsRatesWithoutDoubleCharge() throws Exception {
        long patientId = createPatient();
        long floorId = defaultFloorId();
        long icuTypeId = roomTypeId("ICU");
        long generalTypeId = roomTypeId("General");

        Call icuRoom = post("/api/rooms", Map.of(
                "floorId", floorId, "roomTypeId", icuTypeId,
                "roomNumber", "ICU-" + unique, "dailyCharge", 2000, "initialBeds", 1));
        long icuBedId = icuRoom.data().path("beds").get(0).path("id").asLong();

        Call generalRoom = post("/api/rooms", Map.of(
                "floorId", floorId, "roomTypeId", generalTypeId,
                "roomNumber", "GEN-" + unique, "dailyCharge", 500, "initialBeds", 1));
        long generalRoomId = generalRoom.id();
        long generalBedId = generalRoom.data().path("beds").get(0).path("id").asLong();

        LocalDate today = LocalDate.now();
        Call admitted = post("/api/ipd", Map.of(
                "patientId", patientId,
                "bedId", icuBedId,
                "admittedAt", today.minusDays(8) + "T10:00:00",
                "reason", "Critical observation"));
        assertThat(admitted.status()).isEqualTo(201);
        long ipdId = admitted.id();

        // Reject transferring before admission start or to same bed
        assertThat(post("/api/ipd/" + ipdId + "/transfer", Map.of(
                "bedId", icuBedId, "transferredAt", today.minusDays(5) + "T11:00:00")).status()).isEqualTo(400);
        assertThat(post("/api/ipd/" + ipdId + "/transfer", Map.of(
                "bedId", generalBedId, "transferredAt", today.minusDays(9) + "T11:00:00")).status()).isEqualTo(400);

        // Shift ICU -> General after 3 days
        Call transferred = post("/api/ipd/" + ipdId + "/transfer", Map.of(
                "bedId", generalBedId,
                "transferredAt", today.minusDays(5) + "T11:00:00",
                "note", "Condition stabilized"));
        assertThat(transferred.status()).isEqualTo(200);
        assertThat(get("/api/beds/" + icuBedId).data().path("status").asText()).isEqualTo("AVAILABLE");
        assertThat(get("/api/beds/" + generalBedId).data().path("status").asText()).isEqualTo("OCCUPIED");

        // Changing General room's daily rate later must not alter the snapshotted stay rate (still 500)
        assertThat(put("/api/rooms/" + generalRoomId, Map.of(
                "floorId", floorId, "roomTypeId", generalTypeId,
                "roomNumber", "GEN-" + unique, "dailyCharge", 900, "active", true)).status()).isEqualTo(200);

        // Cannot discharge before the latest transfer time
        assertThat(post("/api/ipd/" + ipdId + "/discharge", Map.of(
                "dischargedAt", today.minusDays(6) + "T09:00:00",
                "dischargeCondition", "IMPROVED",
                "dischargeSummary", "Too early")).status()).isEqualTo(400);

        // Discharge today: 3 days ICU (2000) + 5 days General (500) = 8500
        Call discharged = post("/api/ipd/" + ipdId + "/discharge", Map.of(
                "dischargedAt", today + "T12:00:00",
                "dischargeCondition", "RECOVERED",
                "dischargeSummary", "Stable recovery"));
        assertThat(discharged.status()).isEqualTo(200);
        assertThat(discharged.data().path("stayDays").asLong()).isEqualTo(8);
        assertThat(discharged.data().path("roomChargesTotal").decimalValue()).isEqualByComparingTo("8500");
        assertThat(discharged.data().path("stays").size()).isEqualTo(2);
        assertThat(discharged.data().path("stays").get(0).path("days").asLong()).isEqualTo(3);
        assertThat(discharged.data().path("stays").get(0).path("amount").decimalValue()).isEqualByComparingTo("6000");
        assertThat(discharged.data().path("stays").get(1).path("days").asLong()).isEqualTo(5);
        assertThat(discharged.data().path("stays").get(1).path("dailyRate").decimalValue()).isEqualByComparingTo("500");
        assertThat(discharged.data().path("stays").get(1).path("amount").decimalValue()).isEqualByComparingTo("2500");
        assertThat(get("/api/beds/" + generalBedId).data().path("status").asText()).isEqualTo("AVAILABLE");

        // Report uses stay-segment total rather than current room rate * stayDays
        Call report = get("/api/ipd/report?patientId=" + patientId + "&from=" + today.minusDays(10) + "&to=" + today);
        assertThat(report.status()).isEqualTo(200);
        assertThat(report.data().path("amounts").path("estimatedCharges").decimalValue()).isEqualByComparingTo("8500");

        // Same-day admission + transfer + discharge charges only 1 day total on the target bed (no double charge)
        long sameDayPatient = createPatient();
        Call sameDay = post("/api/ipd", Map.of(
                "patientId", sameDayPatient, "bedId", icuBedId,
                "admittedAt", today + "T09:00:00", "reason", "Short stay"));
        assertThat(post("/api/ipd/" + sameDay.id() + "/transfer", Map.of(
                "bedId", generalBedId, "transferredAt", today + "T11:00:00")).status()).isEqualTo(200);
        Call sameDayDone = post("/api/ipd/" + sameDay.id() + "/discharge", Map.of(
                "dischargedAt", today + "T17:00:00",
                "dischargeCondition", "RECOVERED",
                "dischargeSummary", "Home same day"));
        assertThat(sameDayDone.status()).isEqualTo(200);
        assertThat(sameDayDone.data().path("stayDays").asLong()).isEqualTo(1);
        assertThat(sameDayDone.data().path("stays").get(0).path("days").asLong()).isEqualTo(0);
        assertThat(sameDayDone.data().path("stays").get(1).path("days").asLong()).isEqualTo(1);
        assertThat(sameDayDone.data().path("roomChargesTotal").decimalValue()).isEqualByComparingTo("900");
    }

    @Test
    void buildingFloorsCustomRoomTypesAndFloorRoomsBatchSetup() throws Exception {
        // 1. Custom room type (not limited to hardcoded enums)
        Call nicuType = post("/api/room-types", Map.of(
                "name", "NICU-" + unique,
                "defaultDailyCharge", 6500,
                "description", "Neonatal intensive care",
                "active", true));
        assertThat(nicuType.status()).isEqualTo(201);
        long nicuTypeId = nicuType.id();
        long generalTypeId = roomTypeId("General");

        // 2. Generate 3-floor building starting at Ground Floor (0 -> 0, 1, 2)
        Call building = post("/api/floors/batch", Map.of("totalFloors", 3, "includeGroundFloor", true));
        assertThat(building.status()).isEqualTo(201);
        assertThat(building.data().size()).isGreaterThanOrEqualTo(3);
        long groundFloorId = defaultFloorId();

        // 3. Batch add mixed rooms (different room type, bed counts, and daily prices) on Ground Floor
        Call batchRooms = post("/api/floors/" + groundFloorId + "/rooms/batch", Map.of("rooms", java.util.List.of(
                Map.of("roomNumber", "GW-" + unique, "roomTypeId", generalTypeId, "dailyCharge", 1200, "bedCount", 4, "active", true),
                Map.of("roomNumber", "NC-" + unique, "roomTypeId", nicuTypeId, "dailyCharge", 6500, "bedCount", 2, "active", true))));
        assertThat(batchRooms.status()).isEqualTo(201);
        assertThat(batchRooms.data().size()).isEqualTo(2);
        assertThat(batchRooms.data().get(0).path("beds").size()).isEqualTo(4);
        assertThat(batchRooms.data().get(1).path("beds").size()).isEqualTo(2);

        // 4. Admit patient to custom NICU bed and verify stay snapshots floor + custom roomType
        long nicuBedId = batchRooms.data().get(1).path("beds").get(0).path("id").asLong();
        long patientId = createPatient();
        Call admitted = post("/api/ipd", Map.of(
                "patientId", patientId,
                "bedId", nicuBedId,
                "admittedAt", LocalDate.now() + "T09:00:00",
                "reason", "NICU observation"));
        assertThat(admitted.status()).isEqualTo(201);
        assertThat(admitted.data().path("floorName").asText()).isEqualTo("Ground Floor");
        assertThat(admitted.data().path("roomType").asText()).isEqualTo("NICU-" + unique);
        assertThat(admitted.data().path("stays").get(0).path("roomType").asText()).isEqualTo("NICU-" + unique);

        // Cannot delete room type or floor while rooms exist
        assertThat(call(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete("/api/room-types/" + nicuTypeId), null).status()).isEqualTo(409);
        assertThat(call(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete("/api/floors/" + groundFloorId), null).status()).isEqualTo(409);
    }

    @Test
    void ipdServiceCatalogAndBatchChargesComputeTotalsAndProtectHistory() throws Exception {
        Call service = post("/api/ipd-services", Map.of(
                "name", "Oxygen " + unique,
                "category", "SERVICE",
                "billingUnit", "PER_HOUR",
                "unitPrice", 150,
                "active", true));
        assertThat(service.status()).isEqualTo(201);
        long oxygenId = service.id();
        // Duplicate catalog name rejected
        assertThat(post("/api/ipd-services", Map.of(
                "name", "oxygen " + unique,
                "category", "SERVICE",
                "billingUnit", "PER_HOUR",
                "unitPrice", 200)).status()).isEqualTo(409);

        long patientId = createPatient();
        long bedId = createBed(); // General Rs 1000/day
        LocalDate today = LocalDate.now();
        Call admitted = post("/api/ipd", Map.of(
                "patientId", patientId, "bedId", bedId,
                "admittedAt", today.minusDays(2) + "T10:00:00", "reason", "Respiratory support"));
        long ipdId = admitted.id();

        // Batch add 15 hr Oxygen (2250) + ad-hoc Blood Test (600, FIXED always forces qty 1)
        Call batched = post("/api/ipd/" + ipdId + "/charges/batch", Map.of(
                "chargeDate", today.minusDays(1).toString(),
                "items", java.util.List.of(
                        Map.of("serviceItemId", oxygenId, "quantity", 15),
                        Map.of("description", "CBC & CRP Test", "category", "TEST", "billingUnit", "FIXED", "quantity", 5, "unitPrice", 600))));
        assertThat(batched.status()).isEqualTo(200);
        assertThat(batched.data().path("charges").size()).isEqualTo(2);
        assertThat(batched.data().path("roomChargesTotal").decimalValue()).isEqualByComparingTo("2000");
        assertThat(batched.data().path("serviceChargesTotal").decimalValue()).isEqualByComparingTo("2850");
        assertThat(batched.data().path("subtotalAmount").decimalValue()).isEqualByComparingTo("4850");

        // Changing catalog price in Settings later does not alter already-recorded patient charge
        assertThat(put("/api/ipd-services/" + oxygenId, Map.of(
                "name", "Oxygen " + unique,
                "category", "SERVICE",
                "billingUnit", "PER_HOUR",
                "unitPrice", 250,
                "active", true)).status()).isEqualTo(200);
        assertThat(get("/api/ipd/" + ipdId).data().path("serviceChargesTotal").decimalValue()).isEqualByComparingTo("2850");

        // Remove the custom Blood Test
        long testChargeId = batched.data().path("charges").get(0).path("description").asText().contains("CBC")
                ? batched.data().path("charges").get(0).path("id").asLong()
                : batched.data().path("charges").get(1).path("id").asLong();
        Call removed = call(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete("/api/ipd/" + ipdId + "/charges/" + testChargeId), null);
        assertThat(removed.status()).isEqualTo(200);
        assertThat(removed.data().path("serviceChargesTotal").decimalValue()).isEqualByComparingTo("2250");

        // Per-unit custom charge multiplies quantity * unitPrice
        Call perUnit = post("/api/ipd/" + ipdId + "/charges/batch", Map.of(
                "chargeDate", today.minusDays(1).toString(),
                "items", java.util.List.of(Map.of(
                        "description", "X-Ray Film", "category", "TEST", "billingUnit", "PER_UNIT", "quantity", 3, "unitPrice", 150))));
        assertThat(perUnit.status()).isEqualTo(200);
        assertThat(perUnit.data().path("serviceChargesTotal").decimalValue()).isEqualByComparingTo("2700");

        // Discharge locks further additions
        assertThat(post("/api/ipd/" + ipdId + "/discharge", Map.of(
                "dischargedAt", today + "T10:00:00",
                "dischargeCondition", "RECOVERED",
                "dischargeSummary", "Done")).status()).isEqualTo(200);
        assertThat(post("/api/ipd/" + ipdId + "/charges/batch", Map.of(
                "chargeDate", today.toString(),
                "items", java.util.List.of(Map.of("description", "Late charge", "unitPrice", 100)))).status()).isEqualTo(409);
    }

    @Test
    void dischargeFinalizesBillWithDiscountAndMarksPaid() throws Exception {
        long patientId = createPatient();
        long bedId = createBed(); // Rs 1000/day
        LocalDate today = LocalDate.now();
        long ipdId = post("/api/ipd", Map.of(
                "patientId", patientId, "bedId", bedId,
                "admittedAt", today.minusDays(4) + "T10:00:00", "reason", "Surgery recovery")).id();

        post("/api/ipd/" + ipdId + "/charges/batch", Map.of(
                "chargeDate", today.minusDays(2).toString(),
                "items", java.util.List.of(Map.of("description", "Lab Panel", "category", "TEST", "unitPrice", 1000))));

        // Subtotal = 4 * 1000 + 1000 = 5000. Discount > 5000 is rejected
        assertThat(post("/api/ipd/" + ipdId + "/discharge", Map.of(
                "dischargedAt", today + "T10:00:00",
                "dischargeCondition", "RECOVERED",
                "dischargeSummary", "Stable",
                "discountAmount", 5500,
                "paymentMethod", "UPI")).status()).isEqualTo(400);

        // Apply Rs 500 discount and settle via UPI
        Call discharged = post("/api/ipd/" + ipdId + "/discharge", Map.of(
                "dischargedAt", today + "T10:00:00",
                "dischargeCondition", "RECOVERED",
                "dischargeSummary", "Full recovery",
                "discountAmount", 500,
                "discountReason", "Senior citizen discount",
                "paymentMethod", "UPI",
                "paymentReference", "UPI-REF-991"));
        assertThat(discharged.status()).isEqualTo(200);
        assertThat(discharged.data().path("roomChargesTotal").decimalValue()).isEqualByComparingTo("4000");
        assertThat(discharged.data().path("serviceChargesTotal").decimalValue()).isEqualByComparingTo("1000");
        assertThat(discharged.data().path("subtotalAmount").decimalValue()).isEqualByComparingTo("5000");
        assertThat(discharged.data().path("discountAmount").decimalValue()).isEqualByComparingTo("500");
        assertThat(discharged.data().path("discountReason").asText()).isEqualTo("Senior citizen discount");
        assertThat(discharged.data().path("netPayableAmount").decimalValue()).isEqualByComparingTo("4500");
        assertThat(discharged.data().path("paidAmount").decimalValue()).isEqualByComparingTo("4500");
        assertThat(discharged.data().path("paymentStatus").asText()).isEqualTo("PAID");
        assertThat(discharged.data().path("paymentMethod").asText()).isEqualTo("UPI");
        assertThat(discharged.data().path("paymentReference").asText()).isEqualTo("UPI-REF-991");

        Call report = get("/api/ipd/report?patientId=" + patientId + "&from=" + today.minusDays(10) + "&to=" + today);
        assertThat(report.status()).isEqualTo(200);
        assertThat(report.data().path("amounts").path("collectedTotal").decimalValue()).isEqualByComparingTo("4500");

        // Activity timeline records admit, charge, and discharge with amounts/mode
        Call activity = get("/api/activity?entityType=IPD_ADMISSION&entityId=" + ipdId);
        assertThat(activity.status()).isEqualTo(200);
        String logDump = activity.data().path("content").toString();
        assertThat(logDump).contains("CREATED").contains("CHARGE_ADDED").contains("DISCHARGED").contains("Lab Panel").contains("4500");
    }

    @Test
    void admittedPatientShowsAdmittedStatusInQueueBlocksRebookingAndExposesPastPrescriptionHistory() throws Exception {
        long patientId = createPatient();
        LocalDate today = LocalDate.now();
        String strokes = "[{\"tool\":\"pen\",\"color\":\"#0f172a\",\"size\":2,\"points\":[[10,10],[30,30]]}]";

        // Past completed visit with written prescription
        long pastAppt = post("/api/appointments", booking(patientId, today)).id();
        assertThat(post("/api/appointments/" + pastAppt + "/prescription/complete",
                Map.of("strokes", strokes, "weightStrokes", "[]")).status()).isEqualTo(200);

        // New visit today -> initially SCHEDULED (Waiting)
        long currentAppt = post("/api/appointments", booking(patientId, today.plusDays(1))).id();
        assertThat(get("/api/appointments/" + currentAppt).data().path("status").asText()).isEqualTo("SCHEDULED");

        // Write draft Rx on current visit before admitting
        assertThat(put("/api/appointments/" + currentAppt + "/prescription",
                Map.of("strokes", strokes, "weightStrokes", "[]")).status()).isEqualTo(200);

        // Admit patient -> appointment transitions SCHEDULED -> ADMITTED and can be filtered
        long bedId = createBed();
        Call admitted = post("/api/ipd", admission(patientId, bedId));
        assertThat(admitted.status()).isEqualTo(201);
        Call afterAdmit = get("/api/appointments/" + currentAppt);
        assertThat(afterAdmit.data().path("status").asText()).isEqualTo("ADMITTED");
        assertThat(afterAdmit.data().path("activeIpdId").asLong()).isEqualTo(admitted.id());

        // Filter by ADMITTED returns it
        assertThat(get("/api/appointments?status=ADMITTED").data().path("content").toString()).contains(afterAdmit.data().path("appointmentCode").asText());

        // Re-booking while ADMITTED is rejected (409 Conflict)
        assertThat(post("/api/appointments", booking(patientId, today.plusDays(2))).status()).isEqualTo(409);

        // Priority request not allowed on ADMITTED; prescription stays editable while ADMITTED
        assertThat(post("/api/appointments/" + currentAppt + "/priority", null).status()).isEqualTo(409);
        assertThat(get("/api/appointments/" + currentAppt + "/prescription").data().path("editable").asBoolean()).isTrue();

        // History on currentAppt includes the past COMPLETED visit
        Call history = get("/api/appointments/" + currentAppt + "/prescription/history");
        assertThat(history.status()).isEqualTo(200);
        assertThat(history.data().size()).isEqualTo(1);
        assertThat(history.data().get(0).path("appointmentId").asLong()).isEqualTo(pastAppt);

        // Discharge -> ADMITTED appointment completes; new future visit sees both completed visits in history
        assertThat(post("/api/ipd/" + admitted.id() + "/discharge", Map.of(
                "dischargedAt", today + "T12:00:00",
                "dischargeCondition", "RECOVERED",
                "dischargeSummary", "Recovered")).status()).isEqualTo(200);
        assertThat(get("/api/appointments/" + currentAppt).data().path("status").asText()).isEqualTo("COMPLETED");

        long thirdAppt = post("/api/appointments", booking(patientId, today.plusDays(2))).id();
        Call historyAfterDischarge = get("/api/appointments/" + thirdAppt + "/prescription/history");
        assertThat(historyAfterDischarge.status()).isEqualTo(200);
        assertThat(historyAfterDischarge.data().size()).isEqualTo(2);
    }

    @Test
    void revenueLedgerTracksOpdBookingVoidOnDeleteAndIpdInterimPaymentsAndSettlement() throws Exception {
        long patientId = createPatient();
        LocalDate today = LocalDate.now();

        // 1. Paid OPD consultation creates automatic APPOINTMENT transaction; deleting it voids the transaction
        Call appt = post("/api/appointments", Map.of(
                "patientId", patientId,
                "appointmentDate", today.toString(),
                "paymentMethod", "UPI"));
        assertThat(appt.status()).isEqualTo(201);
        double fee = appt.data().path("fee").asDouble();
        if (fee > 0) {
            Call txns = get("/api/transactions?patientId=" + patientId);
            assertThat(txns.status()).isEqualTo(200);
            assertThat(txns.data().path("content").size()).isEqualTo(1);
            assertThat(txns.data().path("content").get(0).path("sourceType").asText()).isEqualTo("APPOINTMENT");
            assertThat(txns.data().path("content").get(0).path("paymentMethod").asText()).isEqualTo("UPI");

            assertThat(post("/api/appointments/" + appt.id() + "/delete-request", null).status()).isEqualTo(200);
            assertThat(get("/api/transactions?patientId=" + patientId + "&status=VOIDED").data().path("content").size()).isEqualTo(1);
            assertThat(get("/api/transactions/summary?patientId=" + patientId).data().path("totalCollected").decimalValue()).isEqualByComparingTo("0");
        }

        // 2. IPD interim payments + charge removal guard + discharge remaining settlement
        long bedId = createBed(); // Rs 1000/day
        long ipdId = post("/api/ipd", Map.of(
                "patientId", patientId, "bedId", bedId,
                "admittedAt", today.minusDays(5) + "T10:00:00", "reason", "Multi-day treatment")).id();
        // Add Rs 5000 procedure -> subtotal = 5000 + 5000 = 10000
        Call charged = post("/api/ipd/" + ipdId + "/charges/batch", Map.of(
                "chargeDate", today.minusDays(2).toString(),
                "items", java.util.List.of(Map.of("description", "Minor Procedure", "category", "SERVICE", "unitPrice", 5000))));
        long chargeId = charged.data().path("charges").get(0).path("id").asLong();

        // Cannot collect more than running bill (10000)
        assertThat(post("/api/ipd/" + ipdId + "/payments", Map.of("amount", 10500, "paymentMethod", "CASH")).status()).isEqualTo(400);

        // Collect 2 interim payments: Rs 2000 (CASH) + Rs 4500 (UPI) = 6500 paid, balance = 3500
        assertThat(post("/api/ipd/" + ipdId + "/payments", Map.of("amount", 2000, "paymentMethod", "CASH")).status()).isEqualTo(200);
        Call afterSecond = post("/api/ipd/" + ipdId + "/payments", Map.of("amount", 4500, "paymentMethod", "UPI", "paymentReference", "UPI-101"));
        assertThat(afterSecond.status()).isEqualTo(200);
        assertThat(afterSecond.data().path("paidAmount").decimalValue()).isEqualByComparingTo("6500");
        assertThat(afterSecond.data().path("balanceDue").decimalValue()).isEqualByComparingTo("3500");
        assertThat(afterSecond.data().path("payments").size()).isEqualTo(2);

        // Cannot delete the Rs 5000 charge because remaining bill (5000) < already paid (6500)
        assertThat(call(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete("/api/ipd/" + ipdId + "/charges/" + chargeId), null).status()).isEqualTo(409);

        // Discount cannot exceed remaining balance (3500), i.e. netPayable cannot be < 6500 already paid
        assertThat(post("/api/ipd/" + ipdId + "/discharge", Map.of(
                "dischargedAt", today + "T11:00:00",
                "dischargeCondition", "RECOVERED",
                "dischargeSummary", "Stable",
                "discountAmount", 4000,
                "paymentMethod", "CARD")).status()).isEqualTo(400);

        // Valid Rs 500 discount -> netPayable = 9500, final discharge collects remaining 3000 (CARD)
        Call discharged = post("/api/ipd/" + ipdId + "/discharge", Map.of(
                "dischargedAt", today + "T11:00:00",
                "dischargeCondition", "RECOVERED",
                "dischargeSummary", "Stable discharge",
                "discountAmount", 500,
                "paymentMethod", "CARD",
                "paymentReference", "CARD-889"));
        assertThat(discharged.status()).isEqualTo(200);
        assertThat(discharged.data().path("netPayableAmount").decimalValue()).isEqualByComparingTo("9500");
        assertThat(discharged.data().path("paidAmount").decimalValue()).isEqualByComparingTo("9500");
        assertThat(discharged.data().path("balanceDue").decimalValue()).isEqualByComparingTo("0");
        assertThat(discharged.data().path("paymentStatus").asText()).isEqualTo("PAID");
        assertThat(discharged.data().path("payments").size()).isEqualTo(3);

        // Cannot add interim payment after discharge
        assertThat(post("/api/ipd/" + ipdId + "/payments", Map.of("amount", 100, "paymentMethod", "CASH")).status()).isEqualTo(409);

        // Revenue summary matches total collected for this patient (9500) across sources & methods
        Call summary = get("/api/transactions/summary?patientId=" + patientId);
        assertThat(summary.status()).isEqualTo(200);
        assertThat(summary.data().path("totalCollected").decimalValue()).isEqualByComparingTo("9500");
        assertThat(summary.data().path("transactionCount").asLong()).isEqualTo(3);
        assertThat(summary.data().path("bySource").path("IPD_INTERIM").decimalValue()).isEqualByComparingTo("6500");
        assertThat(summary.data().path("bySource").path("IPD_DISCHARGE").decimalValue()).isEqualByComparingTo("3000");
    }

    @Test
    void sharedPhonePatientsFeeChangeSnapshotsAndSafePatientDeletion() throws Exception {
        String sharedPhone = phone();
        LocalDate today = LocalDate.now();
        long siblingA = post("/api/patients", Map.of(
                "fullName", "Sibling A " + unique, "phone", sharedPhone, "gender", "FEMALE",
                "dateOfBirth", today.minusYears(4).toString(),
                "emergencyContactName", "Parent " + unique, "address", "12 Park Road")).id();
        long siblingB = post("/api/patients", Map.of(
                "fullName", "Sibling B " + unique, "phone", sharedPhone, "gender", "MALE",
                "dateOfBirth", today.minusYears(2).toString(),
                "emergencyContactName", "Parent " + unique, "address", "12 Park Road")).id();

        // Both siblings share one mobile number yet book & complete independently on the same day
        long apptA = post("/api/appointments", booking(siblingA, today)).id();
        Call apptB = post("/api/appointments", booking(siblingB, today));
        assertThat(apptB.status()).isEqualTo(201);
        assertThat(patch("/api/appointments/" + apptA + "/status", Map.of("status", "COMPLETED")).status()).isEqualTo(200);
        assertThat(get("/api/appointments/preview?patientId=" + siblingA + "&date=" + today.plusDays(1))
                .data().path("type").asText()).isEqualTo("FOLLOW_UP");
        assertThat(get("/api/appointments/preview?patientId=" + siblingB + "&date=" + today.plusDays(1))
                .data().path("type").asText()).isEqualTo("CONSULTATION");

        // Changing doctor consultationFee affects only future bookings; old appointment & revenue snapshots stay intact
        double oldFee = get("/api/appointments/" + apptA).data().path("fee").asDouble();
        var currentDoctor = json.convertValue(get("/api/doctors/clinic").data(), new com.fasterxml.jackson.core.type.TypeReference<java.util.LinkedHashMap<String, Object>>() {});
        long doctorId = ((Number) currentDoctor.get("id")).longValue();
        currentDoctor.put("consultationFee", oldFee + 250);
        assertThat(put("/api/doctors/" + doctorId, currentDoctor).status()).isEqualTo(200);
        assertThat(get("/api/appointments/" + apptA).data().path("fee").asDouble()).isEqualTo(oldFee);
        long patientC = createPatient();
        Call newBooking = post("/api/appointments", booking(patientC, today));
        assertThat(newBooking.status()).isEqualTo(201);
        assertThat(newBooking.data().path("fee").asDouble()).isEqualTo(oldFee + 250);
        // Restore original fee
        currentDoctor.put("consultationFee", oldFee);
        put("/api/doctors/" + doctorId, currentDoctor);

        // Cannot delete patient while a scheduled appointment exists
        assertThat(call(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete("/api/patients/" + siblingB), null)
                .status()).isEqualTo(409);

        // Complete siblingB appointment & admit+discharge siblingB, then delete siblingB safely
        assertThat(patch("/api/appointments/" + apptB.id() + "/status", Map.of("status", "COMPLETED")).status()).isEqualTo(200);
        long bedId = createBed();
        long ipdId = post("/api/ipd", admission(siblingB, bedId)).id();
        assertThat(call(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete("/api/patients/" + siblingB), null)
                .status()).isEqualTo(409);
        assertThat(post("/api/ipd/" + ipdId + "/discharge", Map.of(
                "dischargedAt", today + "T18:00:00",
                "dischargeCondition", "RECOVERED",
                "dischargeSummary", "Healthy")).status()).isEqualTo(200);

        assertThat(call(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete("/api/patients/" + siblingB), null)
                .status()).isEqualTo(200);
        assertThat(get("/api/patients/" + siblingB).status()).isEqualTo(404);
        assertThat(get("/api/appointments/" + apptB.id()).data().path("patientDeleted").asBoolean()).isTrue();
        assertThat(get("/api/ipd/" + ipdId).data().path("patientDeleted").asBoolean()).isTrue();
    }

    @org.springframework.beans.factory.annotation.Autowired
    private com.clinic.repository.AppointmentRepository appointmentRepo;

    @org.springframework.beans.factory.annotation.Autowired
    private org.springframework.jdbc.core.JdbcTemplate jdbcTemplate;

    @Test
    void openWaitingAppointmentAcrossDatesBlocksBookingUntilMarkedNoShow() throws Exception {
        LocalDate today = LocalDate.now();
        LocalDate future = today.plusDays(3);
        long patientId = createPatient();

        // Future waiting booking also blocks booking today (one open waiting visit across all dates)
        long futureId = post("/api/appointments", booking(patientId, future)).id();
        assertThat(post("/api/appointments", booking(patientId, today)).status()).isEqualTo(409);

        // Cannot mark today's or future booking as NO_SHOW directly (must use delete request)
        assertThat(patch("/api/appointments/" + futureId + "/no-show", null).status()).isEqualTo(400);

        // Simulate past missed booking from 10 days ago (with unique token for that day)
        LocalDate pastDate = today.minusDays(10);
        int nextPastToken = appointmentRepo.maxToken(pastDate) + 1;
        jdbcTemplate.update("UPDATE appointments SET appointment_date = ?, token_number = ? WHERE id = ?",
                pastDate, nextPastToken, futureId);

        // Preview exposes the open waiting conflict
        Call preview = get("/api/appointments/preview?patientId=" + patientId + "&date=" + today);
        assertThat(preview.data().path("openAppointment").path("id").asLong()).isEqualTo(futureId);

        // Booking today still blocked until missed booking is closed
        assertThat(post("/api/appointments", booking(patientId, today)).status()).isEqualTo(409);

        // Mark missed (NO_SHOW) -> closes past waiting visit without granting free follow-up
        Call missed = patch("/api/appointments/" + futureId + "/no-show", null);
        assertThat(missed.status()).isEqualTo(200);
        assertThat(missed.data().path("status").asText()).isEqualTo("NO_SHOW");

        // Preview is now clear and visit is a fresh CONSULTATION (NO_SHOW does not grant free follow-up)
        Call clearPreview = get("/api/appointments/preview?patientId=" + patientId + "&date=" + today);
        assertThat(clearPreview.data().path("openAppointment").isMissingNode() || clearPreview.data().path("openAppointment").isNull()).isTrue();
        assertThat(clearPreview.data().path("type").asText()).isEqualTo("CONSULTATION");

        assertThat(post("/api/appointments", booking(patientId, today)).status()).isEqualTo(201);
    }

    private Map<String, Object> admission(long patientId, long bedId) {
        return Map.of("patientId", patientId, "bedId", bedId,
                "admittedAt", LocalDate.now().minusDays(1) + "T10:00:00", "reason", "Observation");
    }
}
