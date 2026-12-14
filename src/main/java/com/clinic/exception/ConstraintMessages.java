package com.clinic.exception;

import java.util.Map;

/** Translates database constraint names into messages clinic staff can understand. */
final class ConstraintMessages {

    private static final String FALLBACK = "This record conflicts with existing data";

    private static final Map<String, String> MESSAGES = Map.ofEntries(
            Map.entry("uq_appointment_token", "Another booking was saved at the same moment. Please try again"),
            Map.entry("uq_delete_request_pending", "A delete request for this appointment is already waiting for approval"),
            Map.entry("uq_ipd_active_bed", "This bed is already occupied by another patient"),
            Map.entry("uq_ipd_active_patient", "This patient is already admitted"),
            Map.entry("uq_room_number", "A room with this number already exists"),
            Map.entry("uq_room_type_name", "A room type with this name already exists"),
            Map.entry("uq_floor_number", "A floor with this floor number already exists"),
            Map.entry("uq_floor_name", "A floor with this name already exists"),
            Map.entry("uq_bed_number", "A bed with this number already exists in the room"),
            Map.entry("app_users_username_key", "This username is already taken"),
            Map.entry("uq_role_module", "Permission for this role and module already exists"));

    private ConstraintMessages() {
    }

    static String resolve(String rootMessage) {
        if (rootMessage == null) {
            return FALLBACK;
        }
        return MESSAGES.entrySet().stream()
                .filter(entry -> rootMessage.contains(entry.getKey()))
                .map(Map.Entry::getValue)
                .findFirst()
                .orElse(FALLBACK);
    }
}
