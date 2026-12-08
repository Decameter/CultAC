package ac.cult.cultac.companion;

import java.util.concurrent.TimeUnit;
import org.bukkit.Bukkit;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Entity;
import org.bukkit.plugin.Plugin;
import org.jetbrains.annotations.Nullable;

/**
 * Where the companion runs server work. On Paper everything runs on the main thread, as the Bukkit scheduler puts it.
 * On Folia there is no main thread: server-wide work runs on the global region, a player's on the region that owns
 * the player, and timers off the tick threads on the async scheduler.
 */
public final class Scheduling {
    /** Whether this server is Folia (regionised ticking). */
    public static final boolean FOLIA = classExists("io.papermc.paper.threadedregions.RegionizedServer");

    private static final long MILLIS_PER_TICK = 50;

    private Scheduling() {}

    /** Stops a scheduled task; a no-op once it ran or was stopped. */
    @FunctionalInterface
    public interface Handle {
        Handle NONE = () -> {};

        void cancel();
    }

    /**
     * Runs server-wide work: inline when already on the main thread (Folia: the global region), else scheduled there;
     * dropped once the plugin is disabled.
     */
    public static void runGlobal(Plugin plugin, Runnable task) {
        if (FOLIA ? Bukkit.isGlobalTickThread() : Bukkit.isPrimaryThread()) task.run();
        else if (plugin.isEnabled()) runGlobalNextTick(plugin, task);
    }

    /** Schedules server-wide work for the next tick on the main thread (Folia: the global region), never inline. */
    public static void runGlobalNextTick(Plugin plugin, Runnable task) {
        if (FOLIA) Bukkit.getGlobalRegionScheduler().execute(plugin, task);
        else Bukkit.getScheduler().runTask(plugin, task);
    }

    /** Runs server-wide work {@code ticks} ticks from now (at least one). */
    public static Handle runGlobalLater(Plugin plugin, Runnable task, long ticks) {
        long delay = Math.max(1, ticks);
        if (FOLIA) return Bukkit.getGlobalRegionScheduler().runDelayed(plugin, ignored -> task.run(), delay)::cancel;
        return Bukkit.getScheduler().runTaskLater(plugin, task, delay)::cancel;
    }

    /** Repeats server-wide work every {@code period} ticks, the first after {@code delay}. */
    public static Handle runGlobalTimer(Plugin plugin, Runnable task, long delay, long period) {
        if (FOLIA) {
            return Bukkit.getGlobalRegionScheduler()
                    .runAtFixedRate(plugin, ignored -> task.run(), Math.max(1, delay), Math.max(1, period))::cancel;
        }
        return Bukkit.getScheduler().runTaskTimer(plugin, task, delay, period)::cancel;
    }

    /** Repeats work off the tick threads every {@code period} ticks, the first after {@code delay}. */
    public static Handle runAsyncTimer(Plugin plugin, Runnable task, long delay, long period) {
        if (FOLIA) {
            return Bukkit.getAsyncScheduler()
                    .runAtFixedRate(
                            plugin,
                            ignored -> task.run(),
                            Math.max(1, delay) * MILLIS_PER_TICK,
                            Math.max(1, period) * MILLIS_PER_TICK,
                            TimeUnit.MILLISECONDS)::cancel;
        }
        return Bukkit.getScheduler().runTaskTimerAsynchronously(plugin, task, delay, period)::cancel;
    }

    /** Whether the current thread may touch {@code entity}: the main thread on Paper, its region's on Folia. */
    public static boolean owns(Entity entity) {
        return FOLIA ? Bukkit.isOwnedByCurrentRegion(entity) : Bukkit.isPrimaryThread();
    }

    /**
     * Runs work on {@code entity}: inline when this thread owns it, else scheduled on the thread that does. When the
     * entity is removed before the work runs, {@code retired} runs in its place (when given).
     */
    public static void runFor(Plugin plugin, Entity entity, Runnable task, @Nullable Runnable retired) {
        if (owns(entity)) task.run();
        else runForNextTick(plugin, entity, task, retired);
    }

    /** As {@link #runFor}, never inline. */
    public static void runForNextTick(Plugin plugin, Entity entity, Runnable task, @Nullable Runnable retired) {
        if (!plugin.isEnabled()) {
            if (retired != null) retired.run();
            return;
        }
        if (!FOLIA) {
            Bukkit.getScheduler().runTask(plugin, task);
            return;
        }
        if (entity.getScheduler().run(plugin, ignored -> task.run(), retired) == null && retired != null) retired.run();
    }

    /** Runs work on {@code entity} {@code ticks} ticks from now (at least one); {@code retired} as in {@link #runFor}. */
    public static void runForLater(
            Plugin plugin, Entity entity, Runnable task, @Nullable Runnable retired, long ticks) {
        long delay = Math.max(1, ticks);
        if (!FOLIA) {
            Bukkit.getScheduler().runTaskLater(plugin, task, delay);
            return;
        }
        if (entity.getScheduler().runDelayed(plugin, ignored -> task.run(), retired, delay) == null
                && retired != null) {
            retired.run();
        }
    }

    /** Runs work for a command sender: on its entity when it is one, else on the main thread (Folia: global region). */
    public static void runFor(Plugin plugin, CommandSender sender, Runnable task) {
        if (sender instanceof Entity entity) runFor(plugin, entity, task, null);
        else runGlobal(plugin, task);
    }

    private static boolean classExists(String name) {
        try {
            Class.forName(name, false, Scheduling.class.getClassLoader());
            return true;
        } catch (ClassNotFoundException | LinkageError absent) {
            return false;
        }
    }
}
