package com.recordyourwork.app.validation;

public final class ActivityRules {

    private ActivityRules() {
    }

    public static String validate(
            String title,
            String date,
            String startTime,
            String endTime,
            String status,
            double completionPercentage
    ) {
        if (title == null || title.trim().isEmpty()) {
            return "Title is required";
        }
        if (title.trim().length() > 200) {
            return "Title must not exceed 200 characters";
        }
        if (date == null || date.trim().isEmpty()) {
            return "Date is required";
        }
        if (startTime == null || endTime == null || endTime.compareTo(startTime) <= 0) {
            return "End time must be strictly after start time (split overnight activities at midnight)";
        }
        if (completionPercentage < 0 || completionPercentage > 100) {
            return "Completion percentage must be between 0 and 100";
        }
        if ("PARTIALLY_COMPLETED".equals(status) && (completionPercentage <= 0 || completionPercentage >= 100)) {
            return "PARTIALLY_COMPLETED requires completion between 1 and 99";
        }
        if ("NOT_STARTED".equals(status) && completionPercentage != 0) {
            return "NOT_STARTED activity must have 0% completion";
        }
        return null;
    }

    public static boolean overlaps(String startA, String endA, String startB, String endB) {
        return startA.compareTo(endB) < 0 && endA.compareTo(startB) > 0;
    }
}
