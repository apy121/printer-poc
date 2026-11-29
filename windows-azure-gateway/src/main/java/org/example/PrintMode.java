package org.example;

import com.fasterxml.jackson.annotation.JsonCreator;

public enum PrintMode {
    AUTO,
    LABEL_3X2,
    STANDARD;

    @JsonCreator
    public static PrintMode fromJson(String value) {
        return value == null ? AUTO : PrintMode.valueOf(value);
    }
}
