package com.clinic;

import com.clinic.enums.Role;

import org.junit.jupiter.api.Test;
import org.springframework.security.test.context.support.WithAnonymousUser;
import org.springframework.security.test.context.support.WithMockUser;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/** Role and module permissions are enforced by the backend, not only hidden in the UI. */
class AccessControlTest extends ApiTestSupport {

    @Test
    @WithAnonymousUser
    void seededDefaultUsersCanSignInWithDefaultPassword() throws Exception {
        for (String username : List.of("admin", "doctor", "staff")) {
            Call login = post("/api/auth/login", Map.of("username", username, "password", "Test123!"));
            assertThat(login.status()).isEqualTo(200);
            assertThat(login.data().path("username").asText()).isEqualTo(username);
        }
    }

    @Test
    @WithAnonymousUser
    void firstAttemptLoginWorksWithoutPriorCsrfAndLogoutClearsSession() throws Exception {
        byte[] credentials = json.writeValueAsBytes(Map.of("username", "admin", "password", "Test123!"));
        var firstLogin = mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                        .post("/api/auth/login")
                        .contentType(org.springframework.http.MediaType.APPLICATION_JSON)
                        .content(credentials))
                .andReturn().getResponse();
        assertThat(firstLogin.getStatus()).isEqualTo(200);
        assertThat(firstLogin.getCookie("XSRF-TOKEN")).isNotNull();
        assertThat(firstLogin.getCookie("clinic-remember-me")).isNotNull();

        var csrfMissing = mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                        .post("/api/doctors")
                        .contentType(org.springframework.http.MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsBytes(Map.of("fullName", "Dr. Csrf"))))
                .andReturn().getResponse();
        assertThat(csrfMissing.getStatus()).isEqualTo(403);
        assertThat(csrfMissing.getHeader("X-Auth-Reason")).isEqualTo("csrf");

        var logout = mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                        .post("/api/auth/logout")
                        .with(org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf()))
                .andReturn().getResponse();
        assertThat(logout.getStatus()).isEqualTo(200);
        assertThat(logout.getCookie("clinic-remember-me").getMaxAge()).isZero();

        var reLogin = mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                        .post("/api/auth/login")
                        .contentType(org.springframework.http.MediaType.APPLICATION_JSON)
                        .content(credentials))
                .andReturn().getResponse();
        assertThat(reLogin.getStatus()).isEqualTo(200);
    }

    @Test
    @WithAnonymousUser
    void signedOutUsersOnlySeePublicBranding() throws Exception {
        assertThat(get("/api/settings").status()).isEqualTo(200);
        assertThat(get("/api/patients").status()).isEqualTo(401);
    }

    @Test
    @WithMockUser(username = "desk", roles = "STAFF")
    void staffCannotChangeSettingsOrManageUsers() throws Exception {
        assertThat(get("/api/doctors").status()).isEqualTo(200);
        assertThat(post("/api/doctors", Map.of("fullName", "X")).status()).isEqualTo(403);
        assertThat(patch("/api/appointment-delete-requests/1/status", Map.of("status", "APPROVED")).status()).isEqualTo(403);
        assertThat(patch("/api/appointments/1/status", Map.of("status", "COMPLETED")).status()).isEqualTo(403);
        assertThat(put("/api/appointments/1/prescription", Map.of("strokes", "[]")).status()).isEqualTo(403);
        assertThat(post("/api/appointments/1/prescription/complete", Map.of("strokes", "[]")).status()).isEqualTo(403);
        assertThat(patch("/api/walk-ins/1/respond", Map.of("status", "ACCEPTED", "responseType", "IMMEDIATE")).status()).isEqualTo(403);
        assertThat(patch("/api/walk-ins/1/note", Map.of("note", "Test")).status()).isEqualTo(403);
        assertThat(patch("/api/walk-ins/1/status", Map.of("status", "CHECKED_IN")).status()).isEqualTo(403);
        assertThat(patch("/api/walk-ins/1/status", Map.of("status", "COMPLETED")).status()).isEqualTo(403);
        assertThat(post("/api/appointments/1/priority", null).status()).isEqualTo(403);
        assertThat(patch("/api/appointments/99999/priority/acknowledge", null).status()).isNotEqualTo(403);
        assertThat(patch("/api/appointments/99999/no-show", null).status()).isNotEqualTo(403);
        assertThat(call(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete("/api/appointments/1/priority"), null).status()).isEqualTo(403);
        assertThat(get("/api/settings/logo").status()).isNotEqualTo(403);
        assertThat(get("/api/ipd-services").status()).isEqualTo(200);
        assertThat(post("/api/ipd-services", Map.of("name", "Blocked Service")).status()).isEqualTo(403);
        assertThat(get("/api/room-types").status()).isEqualTo(200);
        assertThat(post("/api/room-types", Map.of("name", "Deluxe", "defaultDailyCharge", 4000)).status()).isEqualTo(403);
        assertThat(get("/api/floors").status()).isEqualTo(200);
        assertThat(post("/api/floors/batch", Map.of("totalFloors", 2)).status()).isEqualTo(403);
        assertThat(post("/api/beds", Map.of("roomId", 1, "bedNumber", "B-X")).status()).isEqualTo(403);
        assertThat(post("/api/ipd/99999/charges/batch", Map.of()).status()).isNotEqualTo(403);
        assertThat(get("/api/transactions").status()).isEqualTo(200);
        assertThat(post("/api/ipd/99999/payments", Map.of("amount", 100, "paymentMethod", "CASH")).status()).isNotEqualTo(403);
        assertThat(get("/api/users").status()).isEqualTo(403);
        assertThat(get("/api/permissions").status()).isEqualTo(403);
    }

    @Test
    @WithMockUser(username = "doctor", roles = "DOCTOR")
    void doctorCannotBookCreateGuestOrEditPatients() throws Exception {
        assertThat(get("/api/appointments").status()).isEqualTo(200);
        assertThat(get("/api/walk-ins").status()).isEqualTo(200);
        assertThat(get("/api/patients").status()).isEqualTo(200);
        assertThat(post("/api/appointments", Map.of("patientId", 1)).status()).isEqualTo(403);
        assertThat(post("/api/walk-ins", Map.of("guestName", "Guest")).status()).isEqualTo(403);
        assertThat(patch("/api/walk-ins/1/status", Map.of("status", "CANCELLED")).status()).isEqualTo(403);
        assertThat(post("/api/beds", Map.of("roomId", 1, "bedNumber", "B-X")).status()).isEqualTo(403);
        assertThat(patch("/api/appointments/1/priority/acknowledge", null).status()).isEqualTo(403);
        assertThat(patch("/api/appointment-delete-requests/99999/status", Map.of("status", "APPROVED")).status()).isNotEqualTo(403);
        assertThat(post("/api/ipd", Map.of("patientId", 1)).status()).isNotEqualTo(403);
        assertThat(get("/api/transactions").status()).isEqualTo(200);
        assertThat(post("/api/ipd/99999/payments", Map.of("amount", 100, "paymentMethod", "CASH")).status()).isEqualTo(403);
        assertThat(post("/api/patients", Map.of("fullName", "New", "phone", "9876543210", "gender", "MALE")).status()).isEqualTo(403);
        assertThat(get("/api/users").status()).isEqualTo(403);
        assertThat(get("/api/permissions").status()).isEqualTo(403);
    }

    @Test
    @WithMockUser(username = "admin", roles = "ADMIN")
    void administratorsCannotRemoveTheirOwnSettingsAccess() throws Exception {
        Call change = put("/api/permissions", List.of(Map.of("role", "ADMIN", "module", "SETTINGS", "access", "READ")));
        assertThat(change.status()).isEqualTo(400);
    }

    @Test
    @WithMockUser(username = "admin", roles = "ADMIN")
    void logoUploadRejectsFilesThatAreNotImages() throws Exception {
        var file = new org.springframework.mock.web.MockMultipartFile("file", "evil.png", "image/png", "<svg onload=alert(1)>".getBytes());
        var request = org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart("/api/settings/logo").file(file);
        assertThat(call(request, null).status()).isEqualTo(400);
    }
}
