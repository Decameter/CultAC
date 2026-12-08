package ac.cult.cultac.manager.sanction;

import ac.cult.cultac.CultAPI;
import ac.cult.cultac.checks.Check;
import ac.cult.cultac.platform.api.PlatformServer;
import ac.cult.cultac.player.CultPlayer;
import ac.cult.cultac.utils.anticheat.AlertDetails;
import ac.cult.cultac.utils.anticheat.LogUtil;
import ac.grim.grimac.api.config.ConfigManager;
import java.time.Duration;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Runs a {@link Sanction} on a player, from punishments.yml or a cloud flag. Kicks and bans run the command in
 * {@code cloud.punishments.kick} or {@code .ban} as console, as punishments.yml commands do; a scheduled ban waits in
 * {@link ScheduledBans}; a mitigation goes to the player's backend through {@link ActiveMitigations}. Nothing runs in
 * observe-only mode or while the player's punishments are paused. The same kick or ban runs at most once a minute per
 * player. Command placeholders: %player% %uuid% %server% %label% %cloud_check% %group% %reason%.
 */
public final class Sanctions {
    /** What a sanction is for: the label staff see, the alert group and the cloud check; empty when unknown. */
    public record Source(
            @NotNull String label,
            @NotNull String group,
            @NotNull String check) {
        public static Source of(@NotNull Check check) {
            return new Source(check.getDisplayName(), "", check.getStableKey());
        }
    }

    /** How long a kick or ban that ran keeps the same one from running again for the player. */
    static final long REPEAT_MILLIS = 60_000;

    static final String DEFAULT_REASON = "Unfair Advantage";
    static final String DEFAULT_BAN_DELAY = "15m-45m";

    private static final Map<String, Long> LAST_RUN = new ConcurrentHashMap<>();

    private Sanctions() {}

    /** Runs {@code sanction} on {@code player}, raised by {@code check} for {@code source}; logs what it did. */
    public static void run(
            @NotNull CultPlayer player, @Nullable Check check, @NotNull Sanction sanction, @NotNull Source source) {
        if (player.isObserveOnly() || player.isPunishmentsPaused()) {
            LogUtil.info("[Sanction] " + player.getName() + ": " + sanction.text() + " withheld ("
                    + (player.isObserveOnly() ? "observe-only" : "punishments paused") + ")");
            return;
        }
        ConfigManager config = CultAPI.INSTANCE.getConfigManager().getConfig();
        String server = AlertDetails.server(player);
        switch (sanction) {
            case Sanction.Kick kick -> command(player, check, config, "kick", server, source);
            case Sanction.Ban ban -> {
                ScheduledBans.get().cancel(player.getUniqueId());
                command(player, check, config, "ban", server, source);
            }
            case Sanction.ScheduledBan scheduled -> schedule(player, config, scheduled.delay(), server, source);
            case Sanction.Mitigate mitigate -> mitigate(player, mitigate.mitigation(), source);
        }
    }

    private static void command(
            CultPlayer player, @Nullable Check check, ConfigManager config, String kind, String server, Source source) {
        if (player.isObserveOnly() || player.isPunishmentsPaused()) return;
        String command = filled(config, kind, player.getName(), player.getUniqueId(), server, source);
        if (command == null) {
            LogUtil.info("[Sanction] " + player.getName() + ": " + kind + " for " + source.label()
                    + " runs nothing: cloud.punishments." + kind + " is empty");
            return;
        }
        if (!due(player.getUniqueId(), kind, System.currentTimeMillis())) return;
        LogUtil.info("[Sanction] " + player.getName() + " (" + server + "): " + kind + " for " + source.label() + ": "
                + command);
        try {
            CultAPI.INSTANCE.getScheduler().getGlobalRegionScheduler().run(CultAPI.INSTANCE.getGrimPlugin(), () -> {
                try {
                    PlatformServer platform = CultAPI.INSTANCE.getPlatformServer();
                    boolean ran = true;
                    if (check == null)
                        platform.dispatchCommand(platform.getConsoleSender(), command, player.platformPlayer);
                    else
                        ran = platform.dispatchCommand(
                                platform.getConsoleSender(),
                                command,
                                player.platformPlayer,
                                check,
                                check.getViolations(),
                                source.label());
                    if (!ran) LogUtil.warn("[Sanction] did not run: no server can run it now: " + command);
                } catch (RuntimeException | LinkageError e) {
                    LogUtil.warn("[Sanction] failed: " + command, e);
                }
            });
        } catch (RuntimeException | LinkageError e) {
            LogUtil.warn("[Sanction] could not be scheduled: " + command, e);
        }
    }

    private static void schedule(
            CultPlayer player, ConfigManager config, @Nullable Duration delay, String server, Source source) {
        if (player.isObserveOnly() || player.isPunishmentsPaused()) return;
        String command = filled(config, "ban", player.getName(), player.getUniqueId(), server, source);
        if (command == null) {
            LogUtil.info("[Sanction] " + player.getName() + ": schedule-ban for " + source.label()
                    + " runs nothing: cloud.punishments.ban is empty");
            return;
        }
        Duration wait = delay != null ? delay : randomDelay(config.getStringElse("cloud.punishments.ban-delay", ""));
        long due = System.currentTimeMillis() + wait.toMillis();
        boolean queued = ScheduledBans.get()
                .schedule(
                        player.getUniqueId(),
                        new ScheduledBans.Entry(
                                player.getUniqueId().toString(), player.getName(), command, due, source.label()));
        LogUtil.info("[Sanction] " + player.getName() + " (" + server + "): "
                + (queued ? "ban scheduled in " + DurationText.format(wait) : "a ban is already scheduled")
                + " for " + source.label());
    }

    private static void mitigate(CultPlayer player, Mitigation mitigation, Source source) {
        if (player.isObserveOnly() || player.isPunishmentsPaused()) return;
        boolean sent = ActiveMitigations.get().apply(player, mitigation);
        LogUtil.info("[Sanction] " + player.getName() + ": " + mitigation.text() + " for " + source.label()
                + (sent ? "" : " (their backend has no CultAC companion that takes mitigations yet)"));
    }

    /** A random time in {@code range} ({@code 15m-45m}); the default range when it is not one. */
    static Duration randomDelay(@Nullable String range) {
        Duration[] bounds = DurationText.range(range);
        if (bounds == null) bounds = DurationText.range(DEFAULT_BAN_DELAY);
        long low = bounds[0].toSeconds();
        long high = bounds[1].toSeconds();
        return Duration.ofSeconds(
                low == high ? low : ThreadLocalRandom.current().nextLong(low, high + 1));
    }

    /** The {@code cloud.punishments.<kind>} command filled for the player; null when it is empty. */
    static @Nullable String filled(
            ConfigManager config, String kind, String player, UUID uuid, String server, Source source) {
        String template = config.getStringElse("cloud.punishments." + kind, "");
        if (template == null || template.isBlank()) return null;
        String reason = config.getStringElse("cloud.punishments.reason", DEFAULT_REASON);
        return fill(template, player, uuid, server, source, reason == null ? "" : reason);
    }

    static String fill(String template, String player, UUID uuid, String server, Source source, String reason) {
        return template.replace("%player%", player)
                .replace("%uuid%", uuid.toString())
                .replace("%server%", server)
                .replace("%label%", plain(source.label()))
                .replace("%cloud_check%", plain(source.check()))
                .replace("%group%", plain(source.group()))
                .replace("%reason%", reason)
                .trim();
    }

    /** Whether {@code kind} may run for {@code player} at {@code now}; marks it run when it may. */
    static boolean due(UUID player, String kind, long now) {
        String key = player + ":" + kind;
        boolean[] due = new boolean[1];
        LAST_RUN.compute(key, (k, last) -> {
            due[0] = last == null || now - last >= REPEAT_MILLIS;
            return due[0] ? now : last;
        });
        if (LAST_RUN.size() > 4096) LAST_RUN.values().removeIf(last -> now - last >= REPEAT_MILLIS);
        return due[0];
    }

    /** {@code text} with nothing a command line could split on or run: letters, digits and simple punctuation. */
    static String plain(@Nullable String text) {
        if (text == null) return "";
        return text.replaceAll("[^A-Za-z0-9 ._()-]", "").trim();
    }
}
