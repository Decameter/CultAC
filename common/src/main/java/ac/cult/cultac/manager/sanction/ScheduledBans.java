package ac.cult.cultac.manager.sanction;

import ac.cult.cultac.CultAPI;
import ac.cult.cultac.platform.api.PlatformServer;
import ac.cult.cultac.utils.anticheat.LogUtil;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.reflect.TypeToken;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import org.jetbrains.annotations.Nullable;

/**
 * Bans waiting to run, at most one per player, kept in {@code scheduled-bans.json} in CultAC's folder so a restart
 * runs them when they are due, or at once when it missed their time. Each runs as console when due, for the player
 * wherever they are, or offline; an instant ban for a player drops the one waiting for them.
 */
public final class ScheduledBans {
    /** One waiting ban: the command, already filled, and when it runs, in epoch milliseconds. */
    public record Entry(String player, String name, String command, long due, String reason) {}

    static final String FILE = "scheduled-bans.json";
    private static final long TICK_SECONDS = 5;
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final ScheduledBans INSTANCE = new ScheduledBans();

    ScheduledBans() {}

    private final Map<UUID, Entry> waiting = new LinkedHashMap<>();
    private @Nullable Path file;
    private @Nullable ScheduledExecutorService ticker;
    private Consumer<Entry> runner = ScheduledBans::dispatch;
    private Consumer<String> log = LogUtil::info;
    private Consumer<String> warn = LogUtil::warn;

    public static ScheduledBans get() {
        return INSTANCE;
    }

    /** Loads the waiting bans and starts running them when due; once, later calls do nothing. */
    public synchronized void start() {
        if (ticker != null) return;
        try {
            start(CultAPI.INSTANCE.getGrimPlugin().getDataFolder().toPath().resolve(FILE), true);
        } catch (RuntimeException unavailable) {
            LogUtil.warn("Scheduled bans could not start: " + unavailable);
        }
    }

    synchronized void start(Path at, boolean tick) {
        file = at;
        waiting.clear();
        for (Entry entry : read(at)) {
            try {
                waiting.put(UUID.fromString(entry.player()), entry);
            } catch (IllegalArgumentException unreadable) {
                warn.accept("Scheduled bans: skipped an entry with an unreadable player: " + entry.player());
            }
        }
        if (!waiting.isEmpty()) log.accept("Scheduled bans: " + waiting.size() + " waiting");
        if (!tick) return;
        ScheduledExecutorService executor = Executors.newSingleThreadScheduledExecutor(task -> {
            Thread thread = new Thread(task, "CultAC scheduled bans");
            thread.setDaemon(true);
            return thread;
        });
        executor.scheduleAtFixedRate(() -> runDue(System.currentTimeMillis()), 1, TICK_SECONDS, TimeUnit.SECONDS);
        ticker = executor;
    }

    /** Queues {@code entry}'s ban; false when one already waits for the player, which keeps its time. */
    public synchronized boolean schedule(UUID player, Entry entry) {
        if (ticker == null && file == null) start();
        if (waiting.containsKey(player)) return false;
        waiting.put(player, entry);
        save();
        return true;
    }

    /** Drops the ban waiting for {@code player}; the one dropped, or null. */
    public synchronized @Nullable Entry cancel(UUID player) {
        Entry dropped = waiting.remove(player);
        if (dropped != null) save();
        return dropped;
    }

    /** The ban waiting for {@code player}, or null. */
    public synchronized @Nullable Entry waitingFor(UUID player) {
        return waiting.get(player);
    }

    /** The bans waiting, soonest first. */
    public synchronized List<Entry> waiting() {
        List<Entry> entries = new ArrayList<>(waiting.values());
        entries.sort((a, b) -> Long.compare(a.due(), b.due()));
        return entries;
    }

    /** Runs due bans with {@code runner} and logs to {@code log}, for tests. */
    synchronized void testing(Consumer<Entry> runner, Consumer<String> log) {
        this.runner = runner;
        this.log = log;
        this.warn = log;
    }

    /** Runs the bans due at {@code now}. */
    void runDue(long now) {
        List<Entry> due = new ArrayList<>();
        synchronized (this) {
            waiting.values().removeIf(entry -> {
                if (entry.due() > now) return false;
                due.add(entry);
                return true;
            });
            if (!due.isEmpty()) save();
        }
        for (Entry entry : due) {
            try {
                log.accept("Scheduled ban for " + entry.name() + " (" + entry.reason() + "): " + entry.command());
                runner.accept(entry);
            } catch (RuntimeException | LinkageError e) {
                warn.accept("Scheduled ban failed: " + entry.command() + ": " + e);
            }
        }
    }

    private static void dispatch(Entry entry) {
        CultAPI api = CultAPI.INSTANCE;
        api.getScheduler().getGlobalRegionScheduler().run(api.getGrimPlugin(), () -> {
            PlatformServer server = api.getPlatformServer();
            server.runCommand(
                            server.getConsoleSender(),
                            entry.command(),
                            api.getPlatformPlayerFactory().getFromUUID(UUID.fromString(entry.player())))
                    .whenComplete((outcome, failure) -> {
                        if (failure != null) LogUtil.warn("Scheduled ban failed: " + entry.command(), failure);
                    });
        });
    }

    private List<Entry> read(Path at) {
        if (!Files.isRegularFile(at)) return List.of();
        try {
            List<Entry> entries = GSON.fromJson(
                    Files.readString(at, StandardCharsets.UTF_8), new TypeToken<List<Entry>>() {}.getType());
            return entries == null ? List.of() : entries;
        } catch (IOException | RuntimeException unreadable) {
            warn.accept("Scheduled bans: " + at + " could not be read; starting without it: " + unreadable);
            return List.of();
        }
    }

    private void save() {
        Path at = file;
        if (at == null) return;
        try {
            Files.createDirectories(at.toAbsolutePath().getParent());
            Path temporary = at.resolveSibling(at.getFileName() + ".tmp");
            Files.writeString(temporary, GSON.toJson(new ArrayList<>(waiting.values())), StandardCharsets.UTF_8);
            Files.move(temporary, at, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (IOException | RuntimeException failure) {
            warn.accept("Scheduled bans could not be saved to " + at + ": " + failure);
        }
    }
}
