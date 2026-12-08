package ac.cult.cultac.platform.velocity;

import ac.cult.cultac.platform.api.manager.PermissionRegistrationManager;
import ac.cult.cultac.platform.api.permissions.PermissionDefaultValue;
import com.velocitypowered.api.command.CommandSource;
import com.velocitypowered.api.permission.Tristate;
import com.velocitypowered.api.proxy.Player;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiPredicate;

final class VelocityPermissions implements PermissionRegistrationManager {
    /** What the backend a player is on grants them, which counts where the proxy neither grants nor denies it. */
    private static volatile BiPredicate<UUID, String> backend = (player, node) -> false;

    private final Map<String, Boolean> defaults = new ConcurrentHashMap<>();

    static void backend(BiPredicate<UUID, String> grants) {
        backend = grants;
    }

    @Override
    public void registerPermission(String name, PermissionDefaultValue value) {
        // Velocity has no operator status. Administrative permissions require an explicit grant.
        defaults.put(name, value == PermissionDefaultValue.TRUE || value == PermissionDefaultValue.NOT_OP);
    }

    boolean has(CommandSource source, String node) {
        return has(source, node, defaults.getOrDefault(node, false));
    }

    static boolean has(CommandSource source, String node, boolean fallback) {
        Tristate value = source.getPermissionValue(node);
        if (value != Tristate.UNDEFINED) return value == Tristate.TRUE;
        // A proxy deny wins over the backend's grant; with neither, the default applies.
        return source instanceof Player player && backend.test(player.getUniqueId(), node) || fallback;
    }
}
