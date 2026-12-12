package com.zst4d.scme.scheduling;

import com.zst4d.scme.config.ScmeConfig;

/**
 * Computes the in-flight chunk task window ({@code maxTasks}) for
 * {@code ChunkTaskPriorityQueueSorter} from {@link ScmeConfig}.
 *
 * <p>Vanilla passes {@link Integer#MAX_VALUE} for the chunk sorter, allowing
 * unbounded in-flight chunks. On low-core machines this increases contention
 * between background workers, the main thread, and the render thread.
 */
public final class InFlightWindow {

    private InFlightWindow() {
    }

    /**
     * Returns the {@code maxTasks} cap for the chunk sorter.
     *
     * <p>Respects {@code max.bg.threads} if set lower than the resolved
     * {@link ScmeConfig#workerBudget()}, so SCME composes with vanilla's
     * system property rather than overriding it.
     */
    public static int maxTasks(ScmeConfig config) {
        if (config == null) {
            throw new IllegalArgumentException("config must not be null");
        }
        int budget = config.workerBudget();
        Integer vanillaCap = readVanillaMaxBgThreads();
        if (vanillaCap != null) {
            return Math.max(1, Math.min(budget, vanillaCap));
        }
        return budget;
    }

    static Integer readVanillaMaxBgThreads() {
        String value = System.getProperty("max.bg.threads");
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            int parsed = Integer.parseInt(value.trim());
            return Math.max(1, Math.min(255, parsed));
        } catch (NumberFormatException ignored) {
            return null;
        }
    }
}
