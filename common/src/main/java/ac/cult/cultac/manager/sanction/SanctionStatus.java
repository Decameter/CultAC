package ac.cult.cultac.manager.sanction;

import ac.cult.cultac.CultAPI;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import java.util.function.UnaryOperator;
import java.util.stream.Collectors;
import org.jetbrains.annotations.Nullable;

/**
 * How {@code /cult profile} words a player's sanctions on this proxy: the mitigations in force
 * ({@code %mitigations%}) and the ban waiting for them ({@code %scheduled_ban%}). The wording is in messages.yml;
 * a scheduled ban's reason is not, so callers make it safe for MiniMessage.
 */
public final class SanctionStatus {
    static final String NONE_KEY = "profile-sanction-none";
    static final String NONE = "&7None";
    static final String MITIGATION_KEY = "profile-mitigation";
    static final String MITIGATION = "&f%kind% %amount% &7(%remaining% left)";
    static final String SCHEDULED_BAN_KEY = "profile-scheduled-ban";
    static final String SCHEDULED_BAN = "&fin %remaining% &7(%reason%)";
    private static final String SEPARATOR = "&7, ";

    private SanctionStatus() {}

    /** {@code %mitigations%} for {@code player}; none for a null player. */
    public static String mitigations(@Nullable UUID player) {
        List<Mitigation> active =
                player == null ? List.of() : ActiveMitigations.get().remaining(player);
        return mitigations(active, message(MITIGATION_KEY, MITIGATION), message(NONE_KEY, NONE));
    }

    /** {@code %scheduled_ban%} for {@code player}, its reason passed through {@code safe}; none for a null player. */
    public static String scheduledBan(@Nullable UUID player, UnaryOperator<String> safe) {
        ScheduledBans.Entry entry = player == null ? null : ScheduledBans.get().waitingFor(player);
        return scheduledBan(
                entry,
                System.currentTimeMillis(),
                message(SCHEDULED_BAN_KEY, SCHEDULED_BAN),
                message(NONE_KEY, NONE),
                safe);
    }

    static String mitigations(List<Mitigation> active, String template, String none) {
        if (active.isEmpty()) return none;
        return active.stream()
                .map(mitigation -> template.replace("%kind%", mitigation.kind().displayName())
                        .replace("%amount%", mitigation.percent())
                        .replace("%remaining%", DurationText.format(mitigation.duration())))
                .collect(Collectors.joining(SEPARATOR));
    }

    static String scheduledBan(
            @Nullable ScheduledBans.Entry entry, long now, String template, String none, UnaryOperator<String> safe) {
        if (entry == null) return none;
        long left = entry.due() - now;
        // A ban past due runs on the next check, within seconds.
        String remaining = left <= 0 ? "0s" : DurationText.format(Duration.ofMillis(left + 999));
        String reason = entry.reason() == null || entry.reason().isBlank() ? "-" : safe.apply(entry.reason());
        return template.replace("%remaining%", remaining).replace("%reason%", reason);
    }

    private static String message(String key, String fallback) {
        return CultAPI.INSTANCE.getConfigManager().getConfig().getStringElse(key, fallback);
    }
}
