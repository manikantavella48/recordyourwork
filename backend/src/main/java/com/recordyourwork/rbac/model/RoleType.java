package com.recordyourwork.rbac.model;

import java.util.Locale;

public enum RoleType {
    ADMIN,
    PRINCIPAL,
    HOD,
    FACULTY;

    public static RoleType fromString(String raw) {
        if (raw == null || raw.isBlank()) {
            return FACULTY;
        }
        String upper = raw.trim().toUpperCase(Locale.ROOT);
        if ("USER".equals(upper)) {
            return FACULTY;
        }
        try {
            return RoleType.valueOf(upper);
        } catch (IllegalArgumentException ex) {
            return null;
        }
    }

    public static String normalizeName(String raw) {
        RoleType resolved = fromString(raw);
        return resolved != null ? resolved.name() : FACULTY.name();
    }
}
