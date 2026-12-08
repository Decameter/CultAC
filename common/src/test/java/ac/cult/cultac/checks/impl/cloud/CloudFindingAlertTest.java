package ac.cult.cultac.checks.impl.cloud;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class CloudFindingAlertTest {
    @Test
    void findingAlertsWithItsCategoryGroupAndCheck() {
        CloudAlert alert = Cloud.alert("aim.tiny_yaw", "COMBAT", 0.934, "yaw=0.0004");
        assertEquals("aim.tiny_yaw", alert.shownLabel());
        assertEquals("combat", alert.group());
        assertEquals("93% confidence", alert.information());
        assertEquals("yaw=0.0004", alert.debug());
        assertEquals(List.of(), alert.actions());
    }

    @Test
    void findingReadsAsItsGroupsCloudAlertsLine() {
        CloudAlertFormat format = new CloudAlertFormat(
                "(%label%)",
                List.of("%information% | %debug%"),
                "",
                Map.of("combat", "%player% is fighting suspiciously. %metadata%", "default", "d %metadata%"));
        assertEquals(
                "<hover:show_text:\"93% confidence | yaw=0.0004\">%player% is fighting suspiciously."
                        + " (aim.tiny_yaw)</hover>",
                format.format(Cloud.alert("aim.tiny_yaw", "combat", 0.93, "yaw=0.0004"))
                        .replace('﹪', '%'));
    }

    @Test
    void categoriesMapToGroups() {
        assertEquals("combat", Cloud.group("combat"));
        assertEquals("automation", Cloud.group(" Automation "));
        assertEquals("protocol", Cloud.group("CLIENT"));
        assertNull(Cloud.group(""));
        assertNull(Cloud.group("  "));
    }

    @Test
    void findingWithoutCategoryUsesTheDefaultLine() {
        CloudAlertFormat format = new CloudAlertFormat("(%label%)", List.of(), "", Map.of("default", "d %metadata%"));
        assertEquals("d (x.a)", format.format(Cloud.alert("x.a", "", 1, "")));
    }
}
