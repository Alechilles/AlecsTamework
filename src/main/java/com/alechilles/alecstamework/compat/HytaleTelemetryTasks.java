package com.alechilles.alecstamework.compat;

import com.hypixel.hytale.server.core.task.TaskRegistry;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import javax.annotation.Nullable;

public final class HytaleTelemetryTasks {
    private HytaleTelemetryTasks() {
    }

    @Nullable
    public static ScheduledFuture<?> schedule(TaskRegistry tasks, Runnable task, long delay, TimeUnit unit) {
        try {
            return tasks.schedule(task, delay, unit);
        } catch (RejectedExecutionException shuttingDown) {
            return null;
        }
    }

    @Nullable
    public static ScheduledFuture<?> scheduleWithFixedDelay(TaskRegistry tasks, Runnable task,
                                                           long initialDelay, long delay, TimeUnit unit) {
        try {
            return tasks.scheduleWithFixedDelay(task, initialDelay, delay, unit);
        } catch (RejectedExecutionException shuttingDown) {
            return null;
        }
    }
}
