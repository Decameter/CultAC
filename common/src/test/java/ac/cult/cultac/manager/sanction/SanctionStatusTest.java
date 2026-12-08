package ac.cult.cultac.manager.sanction;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.time.Duration;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.UnaryOperator;
import org.junit.jupiter.api.Test;

class SanctionStatusTest {
    private static final UnaryOperator<String> SAFE = text -> text.replace("<", "\\<");

    @Test
    void wordsEachMitigationInForceOrNone() {
        AtomicLong now = new AtomicLong(1_000_000);
        ActiveMitigations active = new ActiveMitigations(now::get);
        UUID player = UUID.randomUUID();
        assertEquals("none", SanctionStatus.mitigations(active.remaining(player), SanctionStatus.MITIGATION, "none"));

        active.add(player, new Mitigation(Mitigation.Kind.DAMAGE_REDUCTION, 0.15, Duration.ofMinutes(5)));
        active.add(player, new Mitigation(Mitigation.Kind.HIT_CANCEL, 0.125, Duration.ofSeconds(90)));
        now.addAndGet(30_500);

        assertEquals(
                "&fDamage reduction 15% &7(4m30s left)&7, &fHit cancel 12.5% &7(1m left)",
                SanctionStatus.mitigations(active.remaining(player), SanctionStatus.MITIGATION, "none"));

        now.addAndGet(60_000);
        assertEquals(
                List.of(Mitigation.Kind.DAMAGE_REDUCTION),
                active.remaining(player).stream().map(Mitigation::kind).toList());
    }

    @Test
    void wordsTheWaitingBanWithASafeReason() {
        ScheduledBans.Entry entry = new ScheduledBans.Entry(
                UUID.randomUUID().toString(), "Steve", "ban Steve Cheating", 1_000_000 + 754_200, "<red>Unfair");

        assertEquals(
                "&fin 12m35s &7(\\<red>Unfair)",
                SanctionStatus.scheduledBan(entry, 1_000_000, SanctionStatus.SCHEDULED_BAN, "none", SAFE));
        assertEquals(
                "&fin 0s &7(\\<red>Unfair)",
                SanctionStatus.scheduledBan(entry, 2_000_000, SanctionStatus.SCHEDULED_BAN, "none", SAFE));
        assertEquals("none", SanctionStatus.scheduledBan(null, 0, SanctionStatus.SCHEDULED_BAN, "none", SAFE));
    }
}
