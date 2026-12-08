package ac.cult.cultac.companion.bridge;

import ac.cult.cultac.bridge.protocol.BridgeMessage;
import ac.cult.cultac.bridge.protocol.BridgeMessage.Mitigate;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeUnit;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.jetbrains.annotations.Nullable;

/**
 * The proxy's mitigations on this backend: while one lasts, the player's hits on any entity deal less damage
 * ({@link Mitigate#DAMAGE_REDUCTION}) or are cancelled by chance ({@link Mitigate#HIT_CANCEL}). Melee, projectiles and,
 * where Paper names who caused it, other damage such as a crystal they set off count as their hits. The proxy sends
 * them again on every server the player joins while they last.
 */
final class HitMitigations implements CompanionMessageHandler, Listener {
    /** A mitigation in force: its amount until {@code untilNanos}. */
    private record Active(float amount, long untilNanos) {
        boolean lasts(long now) {
            return now - untilNanos < 0;
        }
    }

    private static final int KINDS = 2;
    private static final long MAX_MILLIS = TimeUnit.DAYS.toMillis(30);

    private final Map<UUID, Active[]> byPlayer = new ConcurrentHashMap<>();
    private volatile boolean damageSourceApi = true;

    @Override
    public void onMessage(CompanionSession session, BridgeMessage message) {
        if (message instanceof Mitigate mitigate) apply(session.playerId(), mitigate, System.nanoTime());
    }

    void apply(UUID player, Mitigate mitigate, long now) {
        int kind = mitigate.kind();
        if (kind < 0 || kind >= KINDS || !(mitigate.amount() >= 0f)) return;
        float amount = Math.min(mitigate.amount(), 1f);
        long millis = Math.min(Math.max(mitigate.durationMillis(), 0L), MAX_MILLIS);
        byPlayer.compute(player, (id, current) -> {
            Active[] next = current == null ? new Active[KINDS] : current.clone();
            next[kind] = millis == 0L || amount == 0f
                    ? null
                    : new Active(amount, now + TimeUnit.MILLISECONDS.toNanos(millis));
            for (Active active : next) if (active != null) return next;
            return null;
        });
    }

    /** The amount of {@code kind} in force on {@code player}'s hits at {@code now}; 0 for none. */
    float amount(UUID player, int kind, long now) {
        Active[] active = byPlayer.get(player);
        Active one = active == null ? null : active[kind];
        return one != null && one.lasts(now) ? one.amount() : 0f;
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onDamage(EntityDamageByEntityEvent event) {
        if (byPlayer.isEmpty()) return;
        Player attacker = attacker(event);
        if (attacker == null || attacker.equals(event.getEntity())) return;
        long now = System.nanoTime();
        UUID id = attacker.getUniqueId();
        float cancel = amount(id, Mitigate.HIT_CANCEL, now);
        if (cancel > 0f && ThreadLocalRandom.current().nextFloat() < cancel) {
            event.setCancelled(true);
            return;
        }
        float reduction = amount(id, Mitigate.DAMAGE_REDUCTION, now);
        if (reduction > 0f) event.setDamage(event.getDamage() * (1.0 - reduction));
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onQuit(PlayerQuitEvent event) {
        byPlayer.remove(event.getPlayer().getUniqueId());
    }

    private @Nullable Player attacker(EntityDamageByEntityEvent event) {
        Entity damager = event.getDamager();
        if (damager instanceof Player player) return player;
        if (damager instanceof Projectile projectile && projectile.getShooter() instanceof Player player) return player;
        if (!damageSourceApi) return null;
        try {
            return event.getDamageSource().getCausingEntity() instanceof Player player ? player : null;
        } catch (NoSuchMethodError | NoClassDefFoundError old) {
            damageSourceApi = false; // A server from before Paper's DamageSource API.
            return null;
        }
    }
}
