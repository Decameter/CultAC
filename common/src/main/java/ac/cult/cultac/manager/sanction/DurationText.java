package ac.cult.cultac.manager.sanction;

import java.time.Duration;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.jetbrains.annotations.Nullable;

/** Durations as config and punishments.yml write them: {@code 30s}, {@code 5m}, {@code 1h30m}, {@code 7d}. */
public final class DurationText {
    /** The longest a ban may wait or a mitigation last. */
    public static final Duration MAX = Duration.ofDays(30);

    private static final Pattern PART = Pattern.compile("(\\d{1,9})([smhd])");

    private DurationText() {}

    /** {@code text} as a duration of 1s to {@link #MAX}; null when it is not one. */
    public static @Nullable Duration parse(@Nullable String text) {
        if (text == null) return null;
        String value = text.strip().toLowerCase(Locale.ROOT);
        if (value.isEmpty()) return null;
        Matcher part = PART.matcher(value);
        long seconds = 0;
        int at = 0;
        while (part.find() && part.start() == at) {
            long amount = Long.parseLong(part.group(1));
            seconds += switch (part.group(2)) {
                case "s" -> amount;
                case "m" -> amount * 60;
                case "h" -> amount * 3_600;
                default -> amount * 86_400;
            };
            at = part.end();
            if (seconds > MAX.toSeconds()) return null;
        }
        if (at != value.length() || seconds <= 0) return null;
        return Duration.ofSeconds(seconds);
    }

    /** {@code text} as {@code <min>-<max>} or one duration; null when it is neither, or the range runs backwards. */
    public static Duration @Nullable [] range(@Nullable String text) {
        if (text == null) return null;
        int dash = text.indexOf('-');
        Duration low = parse(dash < 0 ? text : text.substring(0, dash));
        Duration high = dash < 0 ? low : parse(text.substring(dash + 1));
        if (low == null || high == null || high.compareTo(low) < 0) return null;
        return new Duration[] {low, high};
    }

    /** {@code duration} the short way: {@code 1h30m}, {@code 45s}. */
    public static String format(Duration duration) {
        long seconds = Math.max(1, duration.toSeconds());
        StringBuilder text = new StringBuilder();
        long days = seconds / 86_400;
        long hours = seconds % 86_400 / 3_600;
        long minutes = seconds % 3_600 / 60;
        long rest = seconds % 60;
        if (days > 0) text.append(days).append('d');
        if (hours > 0) text.append(hours).append('h');
        if (minutes > 0) text.append(minutes).append('m');
        if (rest > 0) text.append(rest).append('s');
        return text.toString();
    }
}
