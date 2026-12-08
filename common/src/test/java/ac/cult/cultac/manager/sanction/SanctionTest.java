package ac.cult.cultac.manager.sanction;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class SanctionTest {
    @Test
    void punishmentsYmlAndTheCloudWriteTheSameSanctions() {
        assertEquals(new Sanction.Kick(), Sanction.parse("[kick]"));
        assertEquals(new Sanction.Ban(), Sanction.parse("ban"));
        assertEquals(new Sanction.ScheduledBan(null), Sanction.parse("[schedule-ban]"));
        assertEquals(new Sanction.ScheduledBan(Duration.ofMinutes(30)), Sanction.parse("[schedule-ban 30m]"));
        assertEquals(new Sanction.ScheduledBan(Duration.ofSeconds(1800)), Sanction.parse("schedule-ban 1800s"));
        Mitigation reduction = new Mitigation(Mitigation.Kind.DAMAGE_REDUCTION, 0.15, Duration.ofMinutes(5));
        assertEquals(new Sanction.Mitigate(reduction), Sanction.parse("[mitigate:damage-reduction 15% 5m]"));
        assertEquals(new Sanction.Mitigate(reduction), Sanction.parse("mitigate:damage-reduction 0.15 300s"));
        assertEquals(
                new Sanction.Mitigate(new Mitigation(Mitigation.Kind.HIT_CANCEL, 0.125, Duration.ofMinutes(10))),
                Sanction.parse("mitigate:hit-cancel 12.5% 600s"));
        assertEquals("mitigate:damage-reduction 15% 5m", new Sanction.Mitigate(reduction).text());
        assertEquals("schedule-ban 1h30m", new Sanction.ScheduledBan(Duration.ofMinutes(90)).text());
    }

    @Test
    void consoleCommandsAndBadSanctionsAreNotSanctions() {
        assertNull(Sanction.parse("ban %player% cheating"));
        assertFalse(Sanction.looksLike("ban %player% cheating"));
        assertNull(Sanction.parse("[mitigate:damage-reduction 15 5m]"), "15 without % is ambiguous");
        assertNull(Sanction.parse("[mitigate:damage-reduction 150% 5m]"));
        assertNull(Sanction.parse("[mitigate:fly 15% 5m]"));
        assertNull(Sanction.parse("[schedule-ban 31d]"));
        assertTrue(Sanction.looksLike("[mitigate:fly 15% 5m]"));
        assertNull(Sanction.parse("[alert]"));
    }

    @Test
    void durations() {
        assertEquals(Duration.ofMinutes(90), DurationText.parse("1h30m"));
        assertNull(DurationText.parse("90"));
        assertNull(DurationText.parse("5m5"));
        assertEquals("2d3h", DurationText.format(Duration.ofHours(51)));
        Duration[] range = DurationText.range("15m-45m");
        assertEquals(List.of(Duration.ofMinutes(15), Duration.ofMinutes(45)), List.of(range));
        assertNull(DurationText.range("45m-15m"));
        for (int i = 0; i < 50; i++) {
            Duration delay = Sanctions.randomDelay("10m-20m");
            assertTrue(delay.compareTo(Duration.ofMinutes(10)) >= 0 && delay.compareTo(Duration.ofMinutes(20)) <= 0);
        }
        assertEquals(Duration.ofMinutes(5), Sanctions.randomDelay("5m"));
        Duration fallback = Sanctions.randomDelay("nonsense");
        assertTrue(fallback.compareTo(Duration.ofMinutes(15)) >= 0 && fallback.compareTo(Duration.ofMinutes(45)) <= 0);
    }

    @Test
    void commandsAreFilledSafely() {
        UUID player = UUID.randomUUID();
        Sanctions.Source source = new Sanctions.Source("Shield; Break", "combat", "shield.a");
        assertEquals(
                "ban Steve 30d Unfair Advantage (Shield Break)",
                Sanctions.fill(
                        "ban %player% 30d %reason% (%label%)", "Steve", player, "Hub", source, "Unfair Advantage"));
        assertTrue(Sanctions.due(player, "ban", 0));
        assertFalse(Sanctions.due(player, "ban", 1_000));
        assertTrue(Sanctions.due(player, "kick", 1_000));
        assertTrue(Sanctions.due(player, "ban", Sanctions.REPEAT_MILLIS));
    }

    @Test
    void mitigationsKeepTheStrongerAmountAndTheLaterEnd() {
        AtomicLong now = new AtomicLong(1_000);
        ActiveMitigations active = new ActiveMitigations(now::get);
        UUID player = UUID.randomUUID();
        active.add(player, new Mitigation(Mitigation.Kind.DAMAGE_REDUCTION, 0.15, Duration.ofSeconds(60)));
        active.add(player, new Mitigation(Mitigation.Kind.DAMAGE_REDUCTION, 0.10, Duration.ofSeconds(120)));
        active.add(player, new Mitigation(Mitigation.Kind.HIT_CANCEL, 0.25, Duration.ofSeconds(10)));
        Map<Mitigation.Kind, ActiveMitigations.Active> inForce = active.inForce(player);
        assertEquals(new ActiveMitigations.Active(0.15, 121_000), inForce.get(Mitigation.Kind.DAMAGE_REDUCTION));
        now.set(20_000);
        assertEquals(
                Map.of(Mitigation.Kind.DAMAGE_REDUCTION, new ActiveMitigations.Active(0.15, 121_000)),
                active.inForce(player));
        now.set(121_000);
        assertTrue(active.inForce(player).isEmpty());
    }

    @Test
    void scheduledBansSurviveARestartAndRunWhenDue(@TempDir Path folder) throws Exception {
        Path file = folder.resolve(ScheduledBans.FILE);
        UUID player = UUID.randomUUID();
        List<String> log = new ArrayList<>();
        ScheduledBans first = new ScheduledBans();
        first.testing(entry -> {}, log::add);
        first.start(file, false);
        assertTrue(
                first.schedule(player, new ScheduledBans.Entry(player.toString(), "Steve", "ban Steve", 5_000, "Aim")));
        assertFalse(first.schedule(player, new ScheduledBans.Entry(player.toString(), "Steve", "ban Steve", 9, "Aim")));
        assertTrue(Files.readString(file).contains("ban Steve"));

        List<ScheduledBans.Entry> ran = new ArrayList<>();
        ScheduledBans restarted = new ScheduledBans();
        restarted.testing(ran::add, log::add);
        restarted.start(file, false);
        restarted.runDue(4_999);
        assertTrue(ran.isEmpty());
        restarted.runDue(5_000);
        assertEquals(1, ran.size());
        assertEquals(5_000, ran.get(0).due());
        assertTrue(restarted.waiting().isEmpty());

        ScheduledBans again = new ScheduledBans();
        again.testing(entry -> {}, log::add);
        again.start(file, false);
        assertTrue(again.waiting().isEmpty(), "a ban that ran is gone after a restart");
        assertTrue(again.schedule(player, new ScheduledBans.Entry(player.toString(), "Steve", "ban Steve", 1, "Aim")));
        assertEquals("ban Steve", again.cancel(player).command());
        assertNull(again.cancel(player));
    }
}
