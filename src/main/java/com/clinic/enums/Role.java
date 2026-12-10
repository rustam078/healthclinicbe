package com.clinic.enums;

public enum Role {
    ADMIN, DOCTOR, STAFF;

    public String authority() {
        return "ROLE_" + name();
    }
}
