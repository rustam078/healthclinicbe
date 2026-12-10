package com.clinic.enums;

/** Quick doctor response presets (plus CUSTOM for exact minutes, clock time, or specific date). */
public enum WalkInResponseType {
    IMMEDIATE(0),
    WAIT_10_MIN(10),
    WAIT_20_MIN(20),
    WAIT_30_MIN(30),
    WAIT_60_MIN(60),
    TOMORROW(null),
    CUSTOM(null);

    private final Integer defaultMinutes;

    WalkInResponseType(Integer defaultMinutes) {
        this.defaultMinutes = defaultMinutes;
    }

    public Integer defaultMinutes() {
        return defaultMinutes;
    }
}
