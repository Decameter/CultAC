package ac.cult.cultac.manager.sanction;

import ac.cult.cultac.bridge.protocol.BridgeMessage;
import java.time.Duration;
import java.util.Locale;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * A handicap on a player's hits for a while, applied by the CultAC companion on the backend they play on:
 * {@code damage-reduction 15% 5m} takes 15% off every hit, {@code hit-cancel 25% 10m} cancels a quarter of them.
 */
public record Mitigation(
        @NotNull Kind kind, double amount, @NotNull Duration duration) {
    public enum Kind {
        DAMAGE_REDUCTION("damage-reduction", BridgeMessage.Mitigate.DAMAGE_REDUCTION),
        HIT_CANCEL("hit-cancel", BridgeMessage.Mitigate.HIT_CANCEL);

        private final String id;
        private final int wire;

        Kind(String id, int wire) {
            this.id = id;
            this.wire = wire;
        }

        public String id() {
            return id;
        }

        /** How staff read the kind: {@code Damage reduction}. */
        public String displayName() {
            String words = id.replace('-', ' ');
            return Character.toUpperCase(words.charAt(0)) + words.substring(1);
        }

        int wire() {
            return wire;
        }

        static @Nullable Kind of(String id) {
            return switch (id) {
                case "damage-reduction", "damage", "reduce-damage" -> DAMAGE_REDUCTION;
                case "hit-cancel", "hit-cancellation", "cancel-hits" -> HIT_CANCEL;
                default -> null;
            };
        }
    }

    public Mitigation {
        if (!(amount > 0 && amount <= 1)) throw new IllegalArgumentException("a mitigation is above 0 and at most 1");
        if (duration.isNegative() || duration.isZero() || duration.compareTo(DurationText.MAX) > 0)
            throw new IllegalArgumentException("a mitigation lasts 1s to 30d");
    }

    /** {@code damage-reduction 15% 5m}: the kind, a percentage or a fraction from 0 to 1, and how long. */
    public static @Nullable Mitigation parse(@Nullable String text) {
        if (text == null) return null;
        String[] parts = text.strip().toLowerCase(Locale.ROOT).split("\\s+");
        if (parts.length != 3) return null;
        Kind kind = Kind.of(parts[0]);
        Double amount = amount(parts[1]);
        Duration duration = DurationText.parse(parts[2]);
        if (kind == null || amount == null || duration == null || !(amount > 0 && amount <= 1)) return null;
        return new Mitigation(kind, amount, duration);
    }

    /** {@code 15%} as 0.15 and {@code 0.15} as 0.15; null for anything else. */
    static @Nullable Double amount(String text) {
        try {
            if (text.endsWith("%")) return Double.parseDouble(text.substring(0, text.length() - 1)) / 100.0;
            double fraction = Double.parseDouble(text);
            return fraction <= 1 ? fraction : null; // 15 without % would be ambiguous.
        } catch (NumberFormatException notNumber) {
            return null;
        }
    }

    /** {@code damage-reduction 15% 5m}. */
    public String text() {
        return kind.id() + " " + percent() + " " + DurationText.format(duration);
    }

    /** The amount as a percentage: {@code 15%}, {@code 12.5%}. */
    public String percent() {
        double percent = Math.round(amount * 10_000) / 100.0;
        return (percent == Math.rint(percent) ? Long.toString((long) percent) : Double.toString(percent)) + "%";
    }
}
