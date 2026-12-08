package ac.cult.cultac.checks.impl.cloud;

import ac.cult.cultac.checks.Check;
import ac.cult.cultac.manager.sanction.Sanction;
import java.util.List;
import java.util.Locale;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * What the cloud service says about one of its flags: the service's check, the message group CultAC words the alert
 * with ({@code cloud-alerts.checks.<group>}), the label the check passed with the flag, what the check catches, the
 * finding behind the flag and what CultAC does besides the alert. Each text is one line and null when the service sent
 * none. {@code actions} are what the check asked CultAC to do: bans, kicks, scheduled bans and mitigations. As the
 * flag's verbose it reads {@code <label> (<check>) | <debug>}, which the flag history keeps.
 */
public record CloudAlert(
        @Nullable String check,
        @Nullable String group,
        @Nullable String label,
        @Nullable String information,
        @Nullable String debug,
        @NotNull List<Sanction> actions)
        implements Check.FixedText {
    /** The most of a check id, group or label kept. */
    static final int MAX_NAME = 64;
    /** The most of a description or debug kept. */
    static final int MAX_TEXT = 256;

    public CloudAlert {
        check = clean(check, MAX_NAME);
        group = clean(group, MAX_NAME);
        group = group == null ? null : group.toLowerCase(Locale.ROOT);
        label = clean(label, MAX_NAME);
        information = clean(information, MAX_TEXT);
        debug = clean(debug, MAX_TEXT);
        actions = actions == null ? List.of() : List.copyOf(actions);
    }

    /** The actions as punishments.yml writes them, joined by ", "; {@code none} for none. */
    public String actionsText() {
        if (actions.isEmpty()) return "none";
        StringBuilder text = new StringBuilder();
        for (Sanction action : actions) text.append(text.isEmpty() ? "" : ", ").append(action.text());
        return text.toString();
    }

    /** The label shown with the alert: the check's label, else the check's id; null when the service sent neither. */
    public @Nullable String shownLabel() {
        return label != null ? label : check;
    }

    /** The flag's verbose: {@code Shield Break (shield.a) | vl 3.00 | <detail>}. */
    @Override
    public String get() {
        StringBuilder text = new StringBuilder();
        if (label != null) text.append(label);
        if (check != null) text.append(text.isEmpty() ? check : " (" + check + ")");
        if (debug != null) text.append(text.isEmpty() ? debug : " | " + debug);
        return text.toString();
    }

    /** {@code text} as one line of at most {@code max} characters; null when nothing is left. */
    static @Nullable String clean(@Nullable String text, int max) {
        if (text == null) return null;
        StringBuilder line = new StringBuilder(Math.min(text.length(), max));
        for (int i = 0; i < text.length() && line.length() < max; i++) {
            char c = text.charAt(i);
            line.append(Character.isISOControl(c) ? ' ' : c);
        }
        String cleaned = line.toString().trim();
        return cleaned.isEmpty() ? null : cleaned;
    }
}
