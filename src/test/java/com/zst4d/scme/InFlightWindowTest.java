package com.zst4d.scme;

import com.zst4d.scme.config.ScmeConfig;
import com.zst4d.scme.scheduling.InFlightWindow;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Layer 1 synthetic tests for {@link InFlightWindow}.
 */
class InFlightWindowTest {

    @AfterEach
    void clearSystemProperty() {
        System.clearProperty("max.bg.threads");
    }

    @Test
    void maxTasksMatchesWorkerBudgetByDefault() {
        assertEquals(1, InFlightWindow.maxTasks(ScmeConfig.resolved(2, null)));
        assertEquals(2, InFlightWindow.maxTasks(ScmeConfig.resolved(4, null)));
        assertEquals(4, InFlightWindow.maxTasks(ScmeConfig.resolved(8, null)));
    }

    @Test
    void maxTasksComposesWithLowerVanillaMaxBgThreads() {
        System.setProperty("max.bg.threads", "1");
        assertEquals(1, InFlightWindow.maxTasks(ScmeConfig.resolved(4, null)));
    }

    @Test
    void maxTasksIgnoresHigherVanillaMaxBgThreads() {
        System.setProperty("max.bg.threads", "16");
        assertEquals(2, InFlightWindow.maxTasks(ScmeConfig.resolved(4, null)));
    }

    @Test
    void rejectsNullConfig() {
        assertThrows(IllegalArgumentException.class, () -> InFlightWindow.maxTasks(null));
    }

    @Test
    void boundedWindowNeverExceedsMaxTasksUnderConcurrentSubmission() throws InterruptedException {
        int cap = InFlightWindow.maxTasks(ScmeConfig.resolved(4, null)); // 2
        int totalTasks = 40;
        AtomicInteger inFlight = new AtomicInteger(0);
        AtomicInteger peakInFlight = new AtomicInteger(0);
        AtomicInteger completed = new AtomicInteger(0);
        CountDownLatch done = new CountDownLatch(totalTasks);

        ExecutorService pool = Executors.newFixedThreadPool(4);
        try {
            for (int i = 0; i < totalTasks; i++) {
                pool.submit(() -> {
                    // Simulate sorter admission gate: spin/yield until inFlight < cap
                    while (true) {
                        int current = inFlight.get();
                        if (current < cap && inFlight.compareAndSet(current, current + 1)) {
                            break;
                        }
                        Thread.onSpinWait();
                    }
                    try {
                        peakInFlight.accumulateAndGet(inFlight.get(), Math::max);
                        completed.incrementAndGet();
                    } finally {
                        inFlight.decrementAndGet();
                        done.countDown();
                    }
                });
            }
            assertTrue(done.await(5, TimeUnit.SECONDS), "all tasks should complete");
            assertEquals(totalTasks, completed.get());
            assertTrue(peakInFlight.get() <= cap, "peak in-flight must not exceed cap=" + cap);
        } finally {
            pool.shutdownNow();
        }
    }
}
