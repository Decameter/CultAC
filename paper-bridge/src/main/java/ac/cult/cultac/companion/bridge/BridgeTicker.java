package ac.cult.cultac.companion.bridge;

import ac.cult.cultac.bridge.protocol.BridgeMessage.ServerStats;
import org.bukkit.Bukkit;

/** Main-thread (Folia: global region) task, run once a second: publishes server stats and any changed player facts. */
final class BridgeTicker implements Runnable {
    private final BridgeService service;

    BridgeTicker(BridgeService service) {
        this.service = service;
    }

    @Override
    public void run() {
        service.sendPlayerFacts();
        BridgeSession session = service.anySession();
        if (session == null) return;
        float tps = tps();
        if (!Float.isNaN(tps)) session.send(new ServerStats(tps));
    }

    /** The server's one-minute TPS; NaN where the server keeps none of its own (Folia ticks each region apart). */
    private static float tps() {
        try {
            return (float) Bukkit.getTPS()[0];
        } catch (UnsupportedOperationException | IndexOutOfBoundsException unsupported) {
            return Float.NaN;
        }
    }
}
