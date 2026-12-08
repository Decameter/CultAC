package ac.cult.cultac.checks.impl.cloud;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import ac.cult.cultac.manager.sanction.Sanction;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class CloudAlertFormatTest {
    private static final CloudAlert SHIELD = new CloudAlert(
            "shield.a",
            "combat",
            "Shield Break",
            "Swaps to the axe with the same timing",
            "vl 3.00 | gap=1",
            List.of(new Sanction.Ban()));

    @Test
    void groupLineWithMetadataHoverAndClick() {
        CloudAlertFormat format = new CloudAlertFormat(
                "<dark_gray>(%label%)",
                List.of("<gray>Information: <red>%information%", "<gray>Debug: <red>%debug%"),
                "/tp %player%",
                Map.of("combat", "%player% <gray>is fighting suspiciously. %metadata%"));
        assertEquals(
                "<click:run_command:'/tp %player%'><hover:show_text:\"<gray>Information: <red>Swaps to the axe with the"
                        + " same timing<newline><gray>Debug: <red>vl 3.00 | gap=1\">%player% <gray>is fighting"
                        + " suspiciously. <dark_gray>(Shield Break)</hover></click>",
                format.format(SHIELD));
    }

    @Test
    void theUsersPercentMessageSpellingWorks() {
        CloudAlertFormat format =
                new CloudAlertFormat("<dark_gray>(%message)", List.of(), "", Map.of("default", "x %metadata%"));
        assertEquals("x <dark_gray>(Shield Break)", format.format(SHIELD));
    }

    @Test
    void unknownGroupFallsBackToDefaultThenToAlertsFormat() {
        CloudAlert odd = new CloudAlert(null, "weird", "Thing", null, null, List.of());
        assertEquals(
                "d (Thing)",
                new CloudAlertFormat("(%label%)", List.of(), "", Map.of("default", "d %metadata%")).format(odd));
        assertNull(new CloudAlertFormat("(%label%)", List.of(), "", Map.of("combat", "c")).format(odd));
    }

    @Test
    void serviceTextCannotInjectTags() {
        CloudAlert hostile =
                new CloudAlert("x", "combat", "<red>bad\"", null, "<click:run_command:'/op me'>", List.of());
        String line =
                new CloudAlertFormat("%label%", List.of("%debug%"), "", Map.of("combat", "%metadata%")).format(hostile);
        assertTrue(!line.contains("<red>bad") && !line.contains("<click"), line);
    }

    @Test
    void defaultsCoverEveryGroup() {
        for (String group : CloudAlertFormat.GROUPS) {
            String line = CloudAlertFormat.DEFAULTS.format(new CloudAlert(null, group, "L", null, null, List.of()));
            assertTrue(line != null && line.contains("(L)"), group);
        }
    }

    @Test
    void verboseAndLogLine() {
        assertEquals("Shield Break (shield.a) | vl 3.00 | gap=1", SHIELD.get());
        assertEquals(
                "[Cloud] Steve (Lifesteal) combat: Shield Break (shield.a) | vl 3.00 | gap=1 [ban]",
                CloudFlagLog.logLine("Steve", "Lifesteal", SHIELD));
        assertEquals("ban", SHIELD.actionsText());
    }
}
