package ac.cult.cultac.cloud.flags;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.UUID;
import org.junit.jupiter.api.Test;

class CloudFlagAlertTest {
    @Test
    void aFlagCarriesWhatTheServiceSaidAboutIt() {
        com.google.gson.JsonObject json = com.google.gson.JsonParser.parseString(
                        "{\"id\":\"" + UUID.randomUUID() + "\",\"player\":\"" + UUID.randomUUID()
                                + "\",\"flag\":\"CloudAutomation\",\"check\":\"shield.a\",\"group\":\"combat\","
                                + "\"label\":\"Shield Break\",\"information\":\"Axe swaps\",\"debug\":\"vl 2.00\","
                                + "\"actions\":[\"ban\",\"mitigate:damage-reduction 15% 300s\"]}")
                .getAsJsonObject();
        CloudFlags.Flag flag = CloudFlags.flag(json);
        assertEquals(
                new ac.cult.cultac.checks.impl.cloud.CloudAlert(
                        "shield.a",
                        "combat",
                        "Shield Break",
                        "Axe swaps",
                        "vl 2.00",
                        java.util.List.of(
                                new ac.cult.cultac.manager.sanction.Sanction.Ban(),
                                new ac.cult.cultac.manager.sanction.Sanction.Mitigate(
                                        new ac.cult.cultac.manager.sanction.Mitigation(
                                                ac.cult.cultac.manager.sanction.Mitigation.Kind.DAMAGE_REDUCTION,
                                                0.15,
                                                java.time.Duration.ofMinutes(5))))),
                flag.alert());
        json.remove("check");
        json.remove("group");
        json.remove("label");
        json.remove("debug");
        json.add("actions", com.google.gson.JsonNull.INSTANCE);
        assertEquals(null, CloudFlags.flag(json).alert());
    }
}
