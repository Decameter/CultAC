package ac.cult.cultac.manager.sanction;

import ac.cult.cultac.bridge.protocol.BridgeMessage;
import ac.cult.cultac.player.CultPlayer;
import java.time.Duration;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.LongSupplier;

/**
 * The mitigations in force on this proxy's players, by player, so a player who moves to another backend, or leaves and
 * comes back while one lasts, still has it: each new bridge session gets what is left of them ({@link #resend}). A new
 * mitigation of a kind already in force keeps the stronger amount and the later end.
 */
public final class ActiveMitigations {
    /** One kind in force: its amount until {@code untilMillis}. */
    record Active(double amount, long untilMillis) {}

    private static final ActiveMitigations INSTANCE = new ActiveMitigations(System::currentTimeMillis);

    private final Map<UUID, Map<Mitigation.Kind, Active>> byPlayer = new ConcurrentHashMap<>();
    private final LongSupplier clock;

    ActiveMitigations(LongSupplier clock) {
        this.clock = clock;
    }

    public static ActiveMitigations get() {
        return INSTANCE;
    }

    /** Puts {@code mitigation} on {@code player} and sends it to their backend; false when their backend cannot take it. */
    public boolean apply(CultPlayer player, Mitigation mitigation) {
        Active active = add(player.getUniqueId(), mitigation);
        return send(player, mitigation.kind(), active);
    }

    /** Sends {@code player}'s mitigations in force to their backend, as a new bridge session needs. */
    public void resend(CultPlayer player) {
        if (player.isObserveOnly() || player.isPunishmentsPaused()) return;
        Map<Mitigation.Kind, Active> active = inForce(player.getUniqueId());
        for (Map.Entry<Mitigation.Kind, Active> entry : active.entrySet())
            send(player, entry.getKey(), entry.getValue());
    }

    /** {@code player}'s mitigations in force now. */
    Map<Mitigation.Kind, Active> inForce(UUID player) {
        long now = clock.getAsLong();
        Map<Mitigation.Kind, Active> kinds = byPlayer.get(player);
        if (kinds == null) return Map.of();
        Map<Mitigation.Kind, Active> lasting = new EnumMap<>(Mitigation.Kind.class);
        synchronized (kinds) {
            kinds.values().removeIf(active -> active.untilMillis() <= now);
            lasting.putAll(kinds);
        }
        if (lasting.isEmpty()) byPlayer.remove(player, kinds);
        return lasting;
    }

    /** {@code player}'s mitigations in force now, each lasting the time it has left (rounded up to a second). */
    public List<Mitigation> remaining(UUID player) {
        long now = clock.getAsLong();
        List<Mitigation> remaining = new ArrayList<>();
        for (Map.Entry<Mitigation.Kind, Active> entry : inForce(player).entrySet()) {
            long left = entry.getValue().untilMillis() - now;
            if (left <= 0) continue;
            long seconds = Math.min(DurationText.MAX.toSeconds(), (left + 999) / 1000);
            remaining.add(new Mitigation(entry.getKey(), entry.getValue().amount(), Duration.ofSeconds(seconds)));
        }
        return remaining;
    }

    Active add(UUID player, Mitigation mitigation) {
        long now = clock.getAsLong();
        long until = now + mitigation.duration().toMillis();
        Map<Mitigation.Kind, Active> kinds =
                byPlayer.computeIfAbsent(player, id -> new EnumMap<>(Mitigation.Kind.class));
        synchronized (kinds) {
            Active current = kinds.get(mitigation.kind());
            Active next = current == null || current.untilMillis() <= now
                    ? new Active(mitigation.amount(), until)
                    : new Active(
                            Math.max(current.amount(), mitigation.amount()), Math.max(current.untilMillis(), until));
            kinds.put(mitigation.kind(), next);
            return next;
        }
    }

    /** Drops every mitigation on {@code player}, here and on their backend. */
    public void lift(CultPlayer player) {
        Map<Mitigation.Kind, Active> kinds = byPlayer.remove(player.getUniqueId());
        if (kinds == null) return;
        for (Mitigation.Kind kind : Mitigation.Kind.values()) {
            if (player.platformPlayer != null)
                player.platformPlayer.mitigate(new BridgeMessage.Mitigate(kind.wire(), 0f, 0L));
        }
    }

    private boolean send(CultPlayer player, Mitigation.Kind kind, Active active) {
        if (player.platformPlayer == null) return false;
        long left = active.untilMillis() - clock.getAsLong();
        if (left <= 0) return true;
        return player.platformPlayer.mitigate(new BridgeMessage.Mitigate(kind.wire(), (float) active.amount(), left));
    }
}
