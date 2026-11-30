package net.sylphian.minecraft.auction.service;

/** Runs a task on the server's main thread. Injected so the service stays decoupled from Bukkit. */
@FunctionalInterface
public interface MainThreadExecutor {

    /** Schedules the task to run on the main thread. */
    void run(Runnable task);
}
