package ac.cult.cultac.bridge.proxy;

import ac.cult.cultac.bridge.protocol.BridgeMessage;
import ac.cult.cultac.bridge.protocol.BridgeMessage.StaffPermissions;
import ac.cult.cultac.bridge.protocol.ServerCapability;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The staff permissions each player holds on the bridged backend they are on now, so a rank given on one server only
 * works on the proxy while the player is there. A new session, or the end of the current one, takes them all away
 * until that backend reports its own.
 */
public final class BackendPermissions implements BridgeMessageListener {
    /** Told before a player's backend permissions change; {@code apply} makes the change. */
    @FunctionalInterface
    public interface Changes {
        void changing(UUID player, Runnable apply);
    }

    private static final Set<String> NODES = Set.copyOf(StaffPermissions.NODES);

    private final BridgeSessions sessions;
    private final Changes changes;
    private final Map<UUID, Set<String>> granted = new ConcurrentHashMap<>();

    public BackendPermissions(BridgeSessions sessions, Changes changes) {
        this.sessions = sessions;
        this.changes = changes;
    }

    /** Whether {@code player}'s current backend grants {@code node}. Any thread. */
    public boolean granted(UUID player, String node) {
        Set<String> nodes = granted.get(player);
        return nodes != null && nodes.contains(node);
    }

    @Override
    public void onReady(BridgeSession session) {
        if (superseded(session)) return;
        set(session.playerId(), Set.of());
    }

    @Override
    public void onMessage(BridgeSession session, BridgeMessage message) {
        if (!(message instanceof StaffPermissions reported) || !session.has(ServerCapability.STAFF_PERMISSIONS)) return;
        if (sessions.current(session.playerId()) != session) return;
        Set<String> nodes = new LinkedHashSet<>();
        for (String node : reported.granted()) if (NODES.contains(node)) nodes.add(node);
        set(session.playerId(), Set.copyOf(nodes));
    }

    @Override
    public void onClosed(BridgeSession session) {
        if (superseded(session)) return;
        set(session.playerId(), Set.of());
    }

    /** Whether another session than {@code session} is now the player's. */
    private boolean superseded(BridgeSession session) {
        BridgeSession current = sessions.current(session.playerId());
        return current != null && current != session;
    }

    private void set(UUID player, Set<String> nodes) {
        if (nodes.equals(granted.getOrDefault(player, Set.of()))) return;
        changes.changing(player, () -> {
            if (nodes.isEmpty()) granted.remove(player);
            else granted.put(player, nodes);
        });
    }
}
