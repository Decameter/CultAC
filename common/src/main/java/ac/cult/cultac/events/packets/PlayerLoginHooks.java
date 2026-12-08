package ac.cult.cultac.events.packets;

import ac.cult.cultac.CultAPI;
import ac.cult.cultac.cloud.CloudModule;
import ac.cult.cultac.manager.datastore.PlayerToggleStore;
import ac.cult.cultac.network.UserLifecycleHooks;
import ac.cult.cultac.network.protocol.player.User;
import ac.cult.cultac.platform.api.player.PlatformPlayer;
import java.util.function.BiConsumer;
import org.jetbrains.annotations.NotNull;

public class PlayerLoginHooks implements UserLifecycleHooks {

    @Override
    public void onLogin(User user, PlatformPlayer platformPlayer) {
        if (platformPlayer == null) {
            return;
        }

        var config = CultAPI.INSTANCE.getConfigManager();

        CultAPI.INSTANCE.getPortalSync().joined(platformPlayer);

        // An adopted connection keeps its alert subscriptions and session; only the session row is extended.
        if (user.getCultConnection().continuation() != null) {
            CultAPI.INSTANCE
                    .getDataStoreLifecycle()
                    .liveWriteHooks()
                    .onJoinFromUserLogin(platformPlayer, user, System.currentTimeMillis());
            return;
        }

        applyStaffState(platformPlayer);

        CultAPI.INSTANCE
                .getDataStoreLifecycle()
                .liveWriteHooks()
                .onJoinFromUserLogin(platformPlayer, user, System.currentTimeMillis());
    }

    /**
     * The login steps of a player joining on a connection CultAC does not inspect, which need no CultAC player: portal
     * sync, the alert scope, the alert, verbose and brand toggles and spectator hiding.
     */
    public static void joinedUninspected(@NotNull PlatformPlayer platformPlayer) {
        CultAPI.INSTANCE.getPortalSync().joined(platformPlayer);
        applyStaffState(platformPlayer);
    }

    /**
     * Makes a change to {@code platformPlayer}'s permissions with {@code apply}, as when the backend they are on grants
     * other staff permissions, and then treats each of alerts, verbose and brands they gained as at a join: the
     * stored toggle, else the enable-on-join permission, turns it on. One they lost stops at the next message.
     */
    public static void staffPermissionsChanging(@NotNull PlatformPlayer platformPlayer, @NotNull Runnable apply) {
        boolean alerts = platformPlayer.hasPermission("cult.alerts");
        boolean verbose = platformPlayer.hasPermission("cult.verbose");
        boolean brands = platformPlayer.hasPermission("cult.brand");
        apply.run();
        var api = CultAPI.INSTANCE;
        api.getAlertManager().permissionsChanged(platformPlayer);
        var player = api.getPlayerDataManager().getPlayer(platformPlayer.getUniqueId());
        if (player != null) player.updatePermissions();
        api.getPortalSync().permissionsChanged(platformPlayer.getUniqueId());

        boolean gainedAlerts = !alerts && platformPlayer.hasPermission("cult.alerts");
        boolean gainedVerbose = !verbose && platformPlayer.hasPermission("cult.verbose");
        boolean gainedBrands = !brands && platformPlayer.hasPermission("cult.brand");
        boolean becameStaff = !(alerts || verbose || brands) && (gainedAlerts || gainedVerbose || gainedBrands);
        if (becameStaff) api.getAlertManager().loadScope(platformPlayer);
        PlayerToggleStore toggles = api.getDataStoreLifecycle().playerToggleStore();
        if (gainedAlerts) applyToggle(
                platformPlayer,
                toggles,
                PlayerToggleStore.KEY_ALERTS,
                "cult.alerts",
                "cult.alerts.enable-on-join",
                "cult.alerts.enable-on-join.silent",
                (p, silent) -> api.getAlertManager().setAlertsEnabled(p, true, silent),
                (p, value) -> api.getAlertManager().setAlertsEnabled(p, value, true));
        if (gainedVerbose && verboseOnJoin()) applyToggle(
                platformPlayer,
                toggles,
                PlayerToggleStore.KEY_VERBOSE,
                "cult.verbose",
                "cult.verbose.enable-on-join",
                "cult.verbose.enable-on-join.silent",
                (p, silent) -> api.getAlertManager().setVerboseEnabled(p, true, silent),
                (p, value) -> api.getAlertManager().setVerboseEnabled(p, value, true));
        if (gainedBrands) applyToggle(
                platformPlayer,
                toggles,
                PlayerToggleStore.KEY_BRANDS,
                "cult.brand",
                "cult.brand.enable-on-join",
                "cult.brand.enable-on-join.silent",
                (p, silent) -> api.getAlertManager().setBrandsEnabled(p, true, silent),
                (p, value) -> api.getAlertManager().setBrandsEnabled(p, value, true));
        if (becameStaff) CloudModule.staffJoined(platformPlayer);
    }

    /**
     * Loads the alert scope, applies the alert, verbose and brand toggles, reads the cloud's for staff and hides a
     * spectator.
     */
    private static void applyStaffState(@NotNull PlatformPlayer platformPlayer) {
        boolean staff = platformPlayer.hasPermission("cult.alerts")
                || platformPlayer.hasPermission("cult.verbose")
                || platformPlayer.hasPermission("cult.brand");
        if (staff) {
            CultAPI.INSTANCE.getAlertManager().loadScope(platformPlayer);
        }

        PlayerToggleStore toggles = CultAPI.INSTANCE.getDataStoreLifecycle().playerToggleStore();
        applyToggle(
                platformPlayer,
                toggles,
                PlayerToggleStore.KEY_ALERTS,
                "cult.alerts",
                "cult.alerts.enable-on-join",
                "cult.alerts.enable-on-join.silent",
                (p, silent) -> CultAPI.INSTANCE.getAlertManager().toggleAlerts(p, silent),
                (p, value) -> CultAPI.INSTANCE.getAlertManager().setAlertsEnabled(p, value, true));
        if (verboseOnJoin()) applyToggle(
                platformPlayer,
                toggles,
                PlayerToggleStore.KEY_VERBOSE,
                "cult.verbose",
                "cult.verbose.enable-on-join",
                "cult.verbose.enable-on-join.silent",
                (p, silent) -> CultAPI.INSTANCE.getAlertManager().toggleVerbose(p, silent),
                (p, value) -> CultAPI.INSTANCE.getAlertManager().setVerboseEnabled(p, value, true));
        applyToggle(
                platformPlayer,
                toggles,
                PlayerToggleStore.KEY_BRANDS,
                "cult.brand",
                "cult.brand.enable-on-join",
                "cult.brand.enable-on-join.silent",
                (p, silent) -> CultAPI.INSTANCE.getAlertManager().toggleBrands(p, silent),
                (p, value) -> CultAPI.INSTANCE.getAlertManager().setBrandsEnabled(p, value, true));
        if (staff) {
            CloudModule.staffJoined(platformPlayer);
        }

        var config = CultAPI.INSTANCE.getConfigManager();
        if (platformPlayer.hasPermission("cult.spectate")
                && config.getConfig().getBooleanElse("spectators.hide-regardless", false)) {
            CultAPI.INSTANCE.getSpectateManager().onLogin(platformPlayer.getUniqueId());
        }
    }

    /**
     * {@code verbose.enable-on-join}: whether a join turns verbose on, from a stored or cloud toggle or the
     * {@code cult.verbose.enable-on-join} permission. With false, staff start every session with verbose off.
     */
    public static boolean verboseOnJoin() {
        var api = CultAPI.INSTANCE;
        var manager = api == null ? null : api.getConfigManager();
        var config = manager == null ? null : manager.getConfig();
        return config == null || config.getBooleanElse("verbose.enable-on-join", true);
    }

    static void applyToggle(
            @NotNull PlatformPlayer platformPlayer,
            @NotNull PlayerToggleStore toggles,
            @NotNull String key,
            @NotNull String permTogglePath,
            @NotNull String permEnableOnJoin,
            @NotNull String permSilentJoin,
            @NotNull BiConsumer<PlatformPlayer, Boolean> toggle,
            @NotNull BiConsumer<PlatformPlayer, Boolean> applySilent) {
        if (!platformPlayer.hasPermission(permTogglePath)) {
            return;
        }

        Boolean explicit = toggles.current(platformPlayer.getUniqueId(), key);
        if (explicit != null) {
            applySilent.accept(platformPlayer, explicit);
            return;
        }

        // Without an explicit toggle the permission decides at every join and is never stored.
        if (platformPlayer.hasPermission(permEnableOnJoin)) {
            toggle.accept(platformPlayer, platformPlayer.hasPermission(permSilentJoin));
        }
    }
}
