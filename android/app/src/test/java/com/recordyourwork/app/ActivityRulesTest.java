package com.recordyourwork.app;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.recordyourwork.app.validation.ActivityRules;
import org.junit.Test;

public class ActivityRulesTest {

    @Test
    public void validatesTimeOrderAndCompletionRules() {
        assertNotNull(ActivityRules.validate("Night Task", "2026-12-31", "23:00", "01:00", "NOT_STARTED", 0));
        assertNotNull(ActivityRules.validate("Partial", "2026-12-31", "09:00", "10:00", "PARTIALLY_COMPLETED", 100));
        assertNull(ActivityRules.validate("Partial", "2026-12-31", "09:00", "10:00", "PARTIALLY_COMPLETED", 45));
        assertNull(ActivityRules.validate("Done", "2026-12-31", "09:00", "10:00", "COMPLETED", 100));
    }

    @Test
    public void detectsOverlapsAccurately() {
        assertTrue(ActivityRules.overlaps("09:00", "10:00", "09:30", "10:30"));
        assertFalse(ActivityRules.overlaps("09:00", "09:30", "09:30", "10:00"));
    }
}
