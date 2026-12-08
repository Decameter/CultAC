package ac.cult.cultac.companion.bridge;

import ac.cult.cultac.bridge.protocol.BridgeMessage;
import ac.cult.cultac.bridge.protocol.BridgeMessage.Marker;
import ac.cult.cultac.companion.Scheduling;
import com.destroystokyo.paper.event.server.ServerTickEndEvent;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.plugin.Plugin;

/**
 * Answers MARKER frames at the end of the tick that reached them. The server corrects a click or held-slot change it
 * refuses while it handles the packet, and sends the menu's other changes at the player's tick
 * ({@code ServerPlayer#tick}); the answer goes out on the same connection after both.
 *
 * <p>Folia has no server tick end: there the answer goes out from the player's region at the start of its next tick,
 * which is after the player's tick too.
 */
final class TickMarkers implements CompanionMessageHandler, Listener {
    private final Plugin plugin;

    /** Each session's latest marker the server has reached this tick. Main thread only. */
    private final Map<CompanionSession, Integer> reached = new LinkedHashMap<>();

    /** As {@link #reached} on Folia, where each player's region thread writes its own. */
    private final Map<CompanionSession, Integer> reachedByRegion = new ConcurrentHashMap<>();

    TickMarkers(Plugin plugin) {
        this.plugin = plugin;
    }

    @Override
    public void onMessage(CompanionSession session, BridgeMessage message) {
        if (!(message instanceof Marker marker)) return;
        if (Scheduling.FOLIA) session.runInPacketOrder(() -> reachedOnRegion(session, marker.marker()));
        else session.runInPacketOrder(() -> reached.put(session, marker.marker()));
    }

    /** Folia, on the player's region: records the marker, and answers it next tick unless an answer is queued. */
    private void reachedOnRegion(CompanionSession session, int marker) {
        if (reachedByRegion.put(session, marker) != null) return;
        Runnable answer = () -> {
            Integer latest = reachedByRegion.remove(session);
            if (latest != null) session.send(new Marker(latest));
        };
        if (session.player() instanceof Player player) Scheduling.runForLater(plugin, player, answer, answer, 1);
        else answer.run();
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onTickEnd(ServerTickEndEvent event) {
        if (reached.isEmpty()) return;
        reached.forEach((session, marker) -> session.send(new Marker(marker)));
        reached.clear();
    }
}
