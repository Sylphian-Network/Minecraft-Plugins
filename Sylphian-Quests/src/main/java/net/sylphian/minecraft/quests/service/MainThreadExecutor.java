package net.sylphian.minecraft.quests.service;

/** Runs a task on the server's main thread. */
@FunctionalInterface
public interface MainThreadExecutor {

    /** Schedules the task to run on the main thread. */
    void run(Runnable task);
}
