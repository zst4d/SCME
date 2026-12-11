package com.zst4d.scme;

import com.zst4d.scme.config.ScmeConfig;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Layer 1 synthetic tests for the hardware-aware worker budget rule.
 * Pure JVM tests: no Minecraft classes, no threads, no scheduling behaviour.
 * See docs/BENCHMARKING.md.
 */
class ScmeConfigTest {

    @ParameterizedTest
    @CsvSource({
            "1, 1",
            "2, 1",
            "4, 2",
            "8, 4",
            "16, 8",
            "32, 8"
    })
    void automaticBudgetMatchesHardwareRule(int processors, int expected) {
        ScmeConfig config = ScmeConfig.resolved(processors, null);
        assertEquals(expected, config.workerBudget(), "processors=" + processors);
        assertEquals(processors, config.availableProcessors());
        assertTrue(config.workerBudget() >= 1);
        assertTrue(config.workerBudget() <= processors, "budget must never exceed processors");
    }

    @Test
    void userOverrideWinsAndIsClamped() {
        assertEquals(3, ScmeConfig.resolved(4, 3).workerBudget());
        assertEquals(4, ScmeConfig.resolved(4, 99).workerBudget(), "override above processors is clamped down");
        assertEquals(1, ScmeConfig.resolved(4, 0).workerBudget(), "override below 1 is clamped up");
        assertEquals(1, ScmeConfig.resolved(4, -5).workerBudget(), "negative override is clamped up");
    }

    @Test
    void overrideStillHonoursProcessorCap() {
        // Even an explicit user override must not create more workers than processors.
        ScmeConfig config = ScmeConfig.resolved(2, 2);
        assertEquals(2, config.workerBudget());
    }

    @Test
    void invalidProcessorCountsAreRejected() {
        assertThrows(IllegalArgumentException.class, () -> ScmeConfig.resolved(0, null));
        assertThrows(IllegalArgumentException.class, () -> ScmeConfig.resolved(-1, null));
    }

    @Test
    void recordRejectsOutOfRangeBudget() {
        assertThrows(IllegalArgumentException.class, () -> new ScmeConfig(4, 5, "too many"));
        assertThrows(IllegalArgumentException.class, () -> new ScmeConfig(4, 0, "too few"));
        assertThrows(IllegalArgumentException.class, () -> new ScmeConfig(4, 2, " "));
    }
}
