package ac.cult.cultac.checks.impl.cloud;

import ac.grim.grimac.api.config.ConfigManager;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.StringJoiner;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * How a cloud flag's {@code [alert]} reads, from {@code cloud-alerts} in messages.yml: the line of the flag's group,
 * {@code checks.<group>}, else {@code checks.default}, with %metadata% as {@code metadata} filled with the flag's
 * label, the {@code staff-hover} lines on hover and {@code click} run on click. The lines may use every alert
 * placeholder plus %label% %information% %debug% %group% %cloud_check% %actions%. A flag the service said nothing
 * about, or a group without a line and no default, alerts with {@code alerts-format}.
 */
public final class CloudAlertFormat {
    static final String KEY = "cloud-alerts";

    /** The groups the service words its flags by. */
    static final List<String> GROUPS =
            List.of("protocol", "combat", "aiming", "inventory", "totem", "automation", "default");

    static final String PREFIX = "<color:#ff2424>Guard</color> <gray>></gray> <white>%player%</white> "
            + "<dark_gray>(%server%)</dark_gray> ";
    static final String DEFAULT_METADATA = "<dark_gray>(%label%)</dark_gray>";
    static final List<String> DEFAULT_HOVER = List.of(
            "<gray>Information: <red>%information%",
            "<gray>Debug: <red>%debug%", "", "<yellow>Click to teleport to %player%");
    static final String DEFAULT_CLICK = "/tp %player%";
    static final Map<String, String> DEFAULT_CHECKS = Map.of(
            "protocol", PREFIX + "<gray>has a suspicious game protocol. %metadata%",
            "combat", PREFIX + "<gray>is fighting suspiciously. %metadata%",
            "aiming", PREFIX + "<gray>is aiming suspiciously. %metadata%",
            "inventory", PREFIX + "<gray>is interacting with their inventory suspiciously. %metadata%",
            "totem", PREFIX + "<gray>is toteming suspiciously. %metadata%",
            "automation", PREFIX + "<gray>is automating suspiciously. %metadata%",
            "default", PREFIX + "<gray>was flagged by the cloud. %metadata%");

    /** Formats with the defaults above, as a server without {@code cloud-alerts} has. */
    public static final CloudAlertFormat DEFAULTS =
            new CloudAlertFormat(DEFAULT_METADATA, DEFAULT_HOVER, DEFAULT_CLICK, new HashMap<>(DEFAULT_CHECKS));

    private final String metadata;
    private final List<String> hover;
    private final String click;
    private final Map<String, String> checks;

    CloudAlertFormat(String metadata, List<String> hover, String click, Map<String, String> checks) {
        this.metadata = metadata;
        this.hover = List.copyOf(hover);
        this.click = click;
        this.checks = Map.copyOf(checks);
    }

    /** The formats {@code config} sets, each missing one at its default. */
    public static CloudAlertFormat read(ConfigManager config) {
        Map<String, String> checks = new HashMap<>();
        for (String group : GROUPS) {
            String line = config.getStringElse(KEY + ".checks." + group, DEFAULT_CHECKS.get(group));
            if (line != null && !line.isBlank()) checks.put(group, line);
        }
        return new CloudAlertFormat(
                config.getStringElse(KEY + ".metadata", DEFAULT_METADATA),
                config.getStringListElse(KEY + ".staff-hover", DEFAULT_HOVER),
                config.getStringElse(KEY + ".click", DEFAULT_CLICK),
                checks);
    }

    /**
     * The alert line for {@code alert}, its cloud placeholders filled and the alert placeholders left for the alert to
     * fill; null when it has no line, so the alert uses {@code alerts-format}.
     */
    public @Nullable String format(@NotNull CloudAlert alert) {
        String line = alert.group() != null ? checks.get(alert.group()) : null;
        if (line == null) line = checks.get("default");
        if (line == null) return null;
        // Metadata shows only the label the service gave the flag, never its bare check id.
        String shownMetadata = alert.label() == null ? "" : fill(metadata, alert);
        String body = fill(line.replace("%metadata%", shownMetadata), alert).stripTrailing();
        StringJoiner lines = new StringJoiner("<newline>");
        for (String hoverLine : hover) lines.add(fill(hoverLine, alert).replace("\"", "'"));
        String hovered = hover.isEmpty() ? body : "<hover:show_text:\"" + lines + "\">" + body + "</hover>";
        if (click == null || click.isBlank()) return hovered;
        return "<click:run_command:'" + click.replace("'", "") + "'>" + hovered + "</click>";
    }

    /** {@code line} with the cloud placeholders filled from {@code alert}, its texts made safe for MiniMessage. */
    static String fill(String line, CloudAlert alert) {
        String label = safe(alert.shownLabel());
        return line.replace("%label%", label)
                .replace("%message%", label)
                .replace("%message", label)
                .replace("%information%", safe(alert.information()))
                .replace("%debug%", safe(alert.debug()))
                .replace("%group%", safe(alert.group()))
                .replace("%cloud_check%", safe(alert.check()))
                .replace("%actions%", safe(alert.actionsText()))
                .replace("%punishment%", safe(alert.actionsText()));
    }

    /**
     * {@code text} as plain text that cannot open a MiniMessage tag, close a quoted hover or name a placeholder; empty
     * for null.
     */
    static String safe(@Nullable String text) {
        if (text == null) return "";
        return text.replace('<', '‹')
                .replace('>', '›')
                .replace('"', '\'')
                .replace('\\', '/')
                .replace('%', '﹪');
    }
}
