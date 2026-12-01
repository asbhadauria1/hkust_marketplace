package com.hkust.marketplace.services;

import com.hkust.marketplace.utils.AppConfig;

import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;

/**
 * The Timer actor (UC-B12): runs DealService.processDeadlines on a background thread every
 * AppConfig.DEADLINE_TICK. {@code onChange} is called (on that thread) when something changed,
 * so the UI can refresh with Platform.runLater.
 */
public final class DeadlineScheduler {
    private final BooleanSupplier work;
    private final Runnable onChange;
    private ScheduledExecutorService executor;

    public DeadlineScheduler(DealService deals, Runnable onChange) {
        this(deals::processDeadlines, onChange);
    }

    /**
     * Runs {@code work} every tick; {@code work} returns true if it changed something. The app
     * also picks up here what another window saved (Services.syncFromDisk), so open screens follow.
     */
    public DeadlineScheduler(BooleanSupplier work, Runnable onChange) {
        this.work = work;
        this.onChange = onChange;
    }

    public synchronized void start() {
        if (executor != null) return;
        executor = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread t = new Thread(r, "deadline-timer");
            t.setDaemon(true);
            return t;
        });
        long period = AppConfig.DEADLINE_TICK.toMillis();
        executor.scheduleAtFixedRate(this::tick, period, period, TimeUnit.MILLISECONDS);
    }

    private void tick() {
        try {
            if (work.getAsBoolean()) onChange.run();
        } catch (RuntimeException e) {
            // Keep the timer alive; a failed tick is retried on the next one.
            System.err.println("[DeadlineScheduler] " + e);
        }
    }

    public synchronized void stop() {
        if (executor != null) executor.shutdownNow();
        executor = null;
    }
}
