package com.zst4d.scme.config;

/**
 * Hardware-aware worker budget for SCME scheduling decisions.
 *
 * <p>This is a pure value object. It owns no threads and starts nothing.
 * The budget is a cap for future scheduler work, not a promise that SCME
 * will use that many workers. Vanilla chunk work already runs on background
 * threads; SCME must never assume that more threads mean better performance.
 *
 * <p>Rules implemented here (see ARCHITECTURE.md):
 *
 * <ul>
 *   <li>Worker budget never exceeds available processors, and is at least 1.</li>
 *   <li>On 2-thread machines the budget is 1. The main thread and render
 *       work still need CPU, so SCME must not saturate a hyper-threaded
 *       2-core machine with background chunk workers.</li>
 *   <li>On 4-thread machines the budget is 2.</li>
 *   <li>On 8-thread machines the budget is at most 4.</li>
 *   <li>A user override ({@code scme.workerBudget}) wins, but stays within
 *       {@code [1, availableProcessors]}.</li>
 * </ul>
 *
 * <p>There is no config file yet. The system property is the override surface;
 * a config file arrives only when a real scheduler needs one.
 */
public record ScmeConfig(int availableProcessors, int workerBudget, String reason) {

    public static final String WORKER_BUDGET_PROPERTY = "scme.workerBudget";

    public ScmeConfig {
        if (availableProcessors < 1) {
            throw new IllegalArgumentException("availableProcessors must be >= 1");
        }
        if (workerBudget < 1 || workerBudget > availableProcessors) {
            throw new IllegalArgumentException(
                    "workerBudget must be within [1, availableProcessors]");
        }
        if (reason == null || reason.isBlank()) {
            throw new IllegalArgumentException("reason must not be blank");
        }
    }

    /** Resolve the budget for the current machine. */
    public static ScmeConfig resolved() {
        return resolved(Runtime.getRuntime().availableProcessors(), readOverride());
    }

    /**
     * Resolve the budget for a given processor count.
     *
     * @param processors logical processors reported by the JVM
     * @param override user override, or {@code null} for automatic resolution
     */
    public static ScmeConfig resolved(int processors, Integer override) {
        if (processors < 1) {
            throw new IllegalArgumentException("processors must be >= 1");
        }
        if (override != null) {
            int budget = Math.max(1, Math.min(processors, override));
            return new ScmeConfig(processors, budget,
                    "user override " + override + " clamped to [1, " + processors + "]");
        }
        int budget = automaticBudget(processors);
        return new ScmeConfig(processors, budget,
                "automatic hardware-aware budget for " + processors + " logical processors");
    }

    /** Automatic budget rule. Package-private for Layer 1 tests. */
    static int automaticBudget(int processors) {
        if (processors <= 2) {
            return 1;
        }
        if (processors <= 4) {
            return 2;
        }
        if (processors <= 8) {
            return 4;
        }
        // Modern machines: leave headroom for the main/render threads instead
        // of spending every logical processor on background chunk work.
        return Math.min(8, processors - 2);
    }

    /** Read the optional system-property override, or {@code null} if unset or invalid. */
    public static Integer readOverride() {
        String value = System.getProperty(WORKER_BUDGET_PROPERTY);
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            return Integer.valueOf(value.trim());
        } catch (NumberFormatException ignored) {
            return null;
        }
    }
}
