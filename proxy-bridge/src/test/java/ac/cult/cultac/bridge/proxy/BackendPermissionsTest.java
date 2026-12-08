package ac.cult.cultac.bridge.proxy;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import ac.cult.cultac.bridge.protocol.BridgeMessage.StaffPermissions;
import ac.cult.cultac.bridge.protocol.ServerCapability;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Test;

class BackendPermissionsTest {
    private static final UUID PLAYER = UUID.randomUUID();

    private final Map<UUID, BridgeSession> current = new HashMap<>();
    /** What each change was made from: whether the player held cult.alerts just before it. */
    private final List<Boolean> changes = new ArrayList<>();
    private BackendPermissions permissions;

    {
        permissions = new BackendPermissions(
                new BridgeSessions() {
                    @Override
                    public @Nullable BridgeSession current(UUID id) {
                        return current.get(id);
                    }

                    @Override
                    public void addListener(BridgeMessageListener listener) {}

                    @Override
                    public void removeListener(BridgeMessageListener listener) {}
                },
                (id, apply) -> {
                    changes.add(permissions.granted(id, "cult.alerts"));
                    apply.run();
                });
    }

    @Test
    void theCurrentBackendsGrantsHoldUntilItsSessionCloses() {
        FakeBridgeSession lifesteal = new FakeBridgeSession(PLAYER, "lifesteal");
        current.put(PLAYER, lifesteal);
        permissions.onReady(lifesteal);
        assertTrue(changes.isEmpty(), "a player starts with none, so READY changes nothing");

        permissions.onMessage(lifesteal, new StaffPermissions(List.of("cult.alerts", "cult.alerts.enable-on-join")));
        assertTrue(permissions.granted(PLAYER, "cult.alerts"));
        assertTrue(permissions.granted(PLAYER, "cult.alerts.enable-on-join"));
        assertFalse(permissions.granted(PLAYER, "cult.verbose"));
        assertEquals(List.of(false), changes, "the change is announced before it applies");

        permissions.onMessage(lifesteal, new StaffPermissions(List.of("cult.alerts", "cult.alerts.enable-on-join")));
        assertEquals(1, changes.size(), "the same grants again change nothing");

        permissions.onClosed(lifesteal);
        assertFalse(permissions.granted(PLAYER, "cult.alerts"));
        assertEquals(List.of(false, true), changes);
    }

    @Test
    void aNewBackendStartsWithoutTheLastOnesGrants() {
        FakeBridgeSession lifesteal = new FakeBridgeSession(PLAYER, "lifesteal");
        current.put(PLAYER, lifesteal);
        permissions.onMessage(lifesteal, new StaffPermissions(List.of("cult.alerts")));

        FakeBridgeSession hub = new FakeBridgeSession(PLAYER, "hub");
        current.put(PLAYER, hub);
        permissions.onReady(hub);
        assertFalse(permissions.granted(PLAYER, "cult.alerts"));
        permissions.onClosed(lifesteal);
        permissions.onMessage(lifesteal, new StaffPermissions(List.of("cult.alerts")));
        assertFalse(permissions.granted(PLAYER, "cult.alerts"), "the old session no longer speaks for the player");
    }

    @Test
    void onlyStaffNodesFromACapableCompanionCount() {
        FakeBridgeSession lobby = new FakeBridgeSession(PLAYER, "lobby");
        current.put(PLAYER, lobby);
        permissions.onMessage(lobby, new StaffPermissions(List.of("cult.admin", "*", "cult.brand")));
        assertFalse(permissions.granted(PLAYER, "cult.admin"));
        assertFalse(permissions.granted(PLAYER, "*"));
        assertTrue(permissions.granted(PLAYER, "cult.brand"));

        FakeBridgeSession older = new FakeBridgeSession(
                PLAYER, "game", EnumSet.complementOf(EnumSet.of(ServerCapability.STAFF_PERMISSIONS)), 0);
        current.put(PLAYER, older);
        permissions.onReady(older);
        permissions.onMessage(older, new StaffPermissions(List.of("cult.alerts")));
        assertFalse(permissions.granted(PLAYER, "cult.alerts"));
    }
}
