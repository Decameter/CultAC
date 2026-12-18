package ac.cult.cultac.command.render;

import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.jetbrains.annotations.Nullable;

/** A player's sessions added up, newest first: the violations of each check, and the clients they joined with. */
public final class HistoryTotal {
    /** The most sessions added up; older ones are left out and the view says so. */
    public static final int MAX_SESSIONS = 500;

    private final Map<String, Long> checks = new LinkedHashMap<>();
    private final Set<String> versions = new LinkedHashSet<>();
    private final Set<String> brands = new LinkedHashSet<>();
    private int sessions;
    private long violations;

    public void addSession(int clientVersion, @Nullable String clientBrand, long violations) {
        sessions++;
        this.violations += violations;
        versions.add(HistoryComponentRenderer.clientVersionDisplay(clientVersion));
        brands.add(clientBrand == null ? "unknown" : clientBrand);
    }

    public void addCheck(String displayName, long count) {
        checks.merge(displayName, count, Long::sum);
    }

    public int sessions() {
        return sessions;
    }

    public long violations() {
        return violations;
    }

    /** Distinct client versions, the most recently used first. */
    public Set<String> versions() {
        return versions;
    }

    /** Distinct client brands, the most recently used first. */
    public Set<String> brands() {
        return brands;
    }

    /** Each check's violations, the most first. */
    public List<Map.Entry<String, Long>> checks() {
        return checks.entrySet().stream()
                .sorted(Map.Entry.comparingByValue(Comparator.reverseOrder()))
                .toList();
    }
}
