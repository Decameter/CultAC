package ac.cult.cultac.checks.impl.cloud;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class CloudFindingAlertTest {
    private static final CloudAlertFormat FORMAT = new CloudAlertFormat(
            "(%label%)",
            List.of("%information% | %debug%"),
            "",
            Map.of(
                    "inventory",
                    "%player% is interacting with their inventory suspiciously. %metadata%",
                    "default",
                    "d %metadata%"));

    @Test
    void findingAlertsWithItsCategoryGroupCheckAndLabel() {
        CloudAlert alert = Cloud.alert("guard.inventory.b", "INVENTORY", "Moving", 0.934, "dXZ=0.3");
        assertEquals("guard.inventory.b", alert.check());
        assertEquals("inventory", alert.group());
        assertEquals("Moving", alert.label());
        assertEquals("93% confidence", alert.information());
        assertEquals("dXZ=0.3", alert.debug());
        assertEquals(List.of(), alert.actions());
    }

    @Test
    void aLabelShowsAsTheMetadata() {
        assertEquals(
                "<hover:show_text:\"100% confidence | dXZ=0.3\">%player% is interacting with their inventory"
                        + " suspiciously. (Moving)</hover>",
                FORMAT.format(Cloud.alert("guard.inventory.b", "inventory", "Moving", 1, "dXZ=0.3"))
                        .replace('﹪', '%'));
    }

    @Test
    void withoutALabelNoMetadataShows() {
        assertEquals(
                "<hover:show_text:\"100% confidence | dXZ=0.3\">%player% is interacting with their inventory"
                        + " suspiciously.</hover>",
                FORMAT.format(Cloud.alert("guard.inventory.b", "inventory", "", 1, "dXZ=0.3"))
                        .replace('﹪', '%'));
        CloudAlertFormat plain = new CloudAlertFormat("(%label%)", List.of(), "", Map.of("default", "d %metadata%"));
        assertEquals("d", plain.format(Cloud.alert("x.a", "", "  ", 1, "")));
    }

    @Test
    void categoriesMapToGroups() {
        assertEquals("combat", Cloud.group("combat"));
        assertEquals("automation", Cloud.group(" Automation "));
        assertEquals("protocol", Cloud.group("CLIENT"));
        assertNull(Cloud.group(""));
        assertNull(Cloud.group("  "));
    }
}
