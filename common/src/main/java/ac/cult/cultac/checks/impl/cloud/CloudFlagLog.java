package ac.cult.cultac.checks.impl.cloud;

import ac.cult.cultac.checks.Check;
import ac.cult.cultac.manager.sanction.Sanction;
import ac.cult.cultac.manager.sanction.Sanctions;
import ac.cult.cultac.player.CultPlayer;
import ac.cult.cultac.utils.anticheat.AlertDetails;
import ac.cult.cultac.utils.anticheat.LogUtil;
import org.jetbrains.annotations.NotNull;

/** Logs each committed cloud flag the service said something about, and runs the actions its check asked for. */
public final class CloudFlagLog {
    private CloudFlagLog() {}

    /** Logs {@code alert}, a flag of {@code check} that just committed, and runs its actions. */
    public static void flagged(@NotNull CultPlayer player, @NotNull Check check, @NotNull CloudAlert alert) {
        String server = AlertDetails.server(player);
        LogUtil.info(logLine(player.getName(), server, alert));
        if (alert.actions().isEmpty()) return;
        Sanctions.Source source = new Sanctions.Source(
                alert.shownLabel() == null ? check.getDisplayName() : alert.shownLabel(),
                alert.group() == null ? "" : alert.group(),
                alert.check() == null ? "" : alert.check());
        for (Sanction action : alert.actions()) Sanctions.run(player, check, action, source);
    }

    /** {@code Steve (Lifesteal) combat: Shield Break (shield.a) | vl 3.00 | ... [ban]}. */
    static String logLine(String player, String server, CloudAlert alert) {
        String group = alert.group() != null ? alert.group() : "cloud";
        String actions = alert.actions().isEmpty() ? "" : " [" + alert.actionsText() + "]";
        return "[Cloud] " + player + " (" + server + ") " + group + ": " + alert.get() + actions;
    }
}
