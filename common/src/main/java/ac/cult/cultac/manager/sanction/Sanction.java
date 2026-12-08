package ac.cult.cultac.manager.sanction;

import java.time.Duration;
import java.util.Locale;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * What CultAC does to a player besides alerting: a kick, a ban, a ban that waits, or a {@link Mitigation}. Written the
 * same way in punishments.yml and in the cloud's flags: {@code [kick]}, {@code [ban]}, {@code [schedule-ban]} (after a
 * random time in {@code cloud.punishments.ban-delay}), {@code [schedule-ban 30m]}, {@code
 * [mitigate:damage-reduction 15% 5m]}, {@code [mitigate:hit-cancel 25% 10m]}. {@link Sanctions} runs them.
 */
public sealed interface Sanction {
    /** As punishments.yml writes it, without the brackets. */
    String text();

    record Kick() implements Sanction {
        @Override
        public String text() {
            return "kick";
        }
    }

    record Ban() implements Sanction {
        @Override
        public String text() {
            return "ban";
        }
    }

    /** A ban after {@code delay}, or after a random time in {@code cloud.punishments.ban-delay} when null. */
    record ScheduledBan(@Nullable Duration delay) implements Sanction {
        @Override
        public String text() {
            return delay == null ? "schedule-ban" : "schedule-ban " + DurationText.format(delay);
        }
    }

    record Mitigate(@NotNull Mitigation mitigation) implements Sanction {
        @Override
        public String text() {
            return "mitigate:" + mitigation.text();
        }
    }

    /** The sanction {@code text} names, with or without its brackets; null for anything else, a console command. */
    static @Nullable Sanction parse(@Nullable String text) {
        if (text == null) return null;
        String value = text.strip();
        if (value.startsWith("[") && value.endsWith("]"))
            value = value.substring(1, value.length() - 1).strip();
        else if (value.startsWith("[") || value.endsWith("]")) return null;
        String lower = value.toLowerCase(Locale.ROOT);
        switch (lower) {
            case "kick":
                return new Kick();
            case "ban":
                return new Ban();
            case "schedule-ban", "scheduled-ban":
                return new ScheduledBan(null);
            default:
                break;
        }
        for (String prefix : new String[] {"schedule-ban ", "scheduled-ban "}) {
            if (lower.startsWith(prefix)) {
                Duration delay = DurationText.parse(lower.substring(prefix.length()));
                return delay == null ? null : new ScheduledBan(delay);
            }
        }
        for (String prefix : new String[] {"mitigate:", "mitigate "}) {
            if (lower.startsWith(prefix)) {
                Mitigation mitigation = Mitigation.parse(lower.substring(prefix.length()));
                return mitigation == null ? null : new Mitigate(mitigation);
            }
        }
        return null;
    }

    /** Whether {@code command}, a punishments.yml command, is written as a sanction, readable or not. */
    static boolean looksLike(@NotNull String command) {
        String lower = command.strip().toLowerCase(Locale.ROOT);
        return lower.equals("[kick]")
                || lower.equals("[ban]")
                || lower.startsWith("[schedule-ban")
                || lower.startsWith("[scheduled-ban")
                || lower.startsWith("[mitigate");
    }
}
