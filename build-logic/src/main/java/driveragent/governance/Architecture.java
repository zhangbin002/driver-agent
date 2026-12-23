package driveragent.governance;

import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.Set;
import java.util.function.Consumer;

final class Architecture {
    static final String PACKAGE_ROOT = "io.github.zhangbin002.driveragent";
    static final String ADAPTER_CONTAINER = ":adapter";
    private static final Map<String, String> PACKAGES = Map.ofEntries(
        Map.entry(":app", "app"),
        Map.entry(":ui", "ui"),
        Map.entry(":protocol", "protocol"),
        Map.entry(":application", "application"),
        Map.entry(":runtime", "runtime"),
        Map.entry(":ports", "ports"),
        Map.entry(":domain", "domain"),
        Map.entry(":adapter:asr", "adapter.asr"),
        Map.entry(":adapter:cloud", "adapter.cloud"),
        Map.entry(":adapter:files", "adapter.files"),
        Map.entry(":adapter:storage", "adapter.storage"),
        Map.entry(":adapter:vehicle-sim", "adapter.vehiclesim")
    );
    private static final Set<String> ADAPTER_DEPENDENCIES = Set.of(":ports", ":protocol", ":domain");
    private static final Map<String, Set<String>> DEPENDENCIES = Map.of(
        ":ui", Set.of(":ports", ":domain"),
        ":protocol", Set.of(":domain"),
        ":application", Set.of(":runtime", ":ports", ":domain"),
        ":runtime", Set.of(":ports", ":domain"),
        ":ports", Set.of(":domain"),
        ":domain", Set.of()
    );

    private Architecture() {
    }

    static Set<String> modules() {
        return PACKAGES.keySet();
    }

    static String packageName(String module) {
        return PACKAGES.containsKey(module) ? PACKAGE_ROOT + "." + PACKAGES.get(module) : null;
    }

    static String packageOwner(String reference) {
        return modules().stream()
            .filter(module -> isWithin(reference, packageName(module)))
            .findFirst().orElse(null);
    }

    static boolean isWithin(String reference, String namespace) {
        return reference.equals(namespace) || reference.startsWith(namespace + ".");
    }

    static Set<String> allowedDirect(String module) {
        if (module.equals(":app")) {
            var allowed = new HashSet<>(modules());
            allowed.remove(module);
            return allowed;
        }
        if (modules().contains(module) && module.startsWith(":adapter:")) {
            return ADAPTER_DEPENDENCIES;
        }
        return DEPENDENCIES.getOrDefault(module, Set.of());
    }

    static Set<String> allowedTransitive(String module) {
        var reachable = new HashSet<String>();
        Queue<String> pending = new ArrayDeque<>(allowedDirect(module));
        while (!pending.isEmpty()) {
            String target = pending.remove();
            if (reachable.add(target)) {
                pending.addAll(allowedDirect(target));
            }
        }
        return reachable;
    }

    static void checkDeclaredGraph(Map<String, Set<String>> graph, Consumer<String> report) {
        graph.forEach((source, targets) -> {
            targets.stream().filter(target -> !allowedDirect(source).contains(target))
                .sorted().forEach(target -> report.accept("[DirectDependency] " + source + " -> " + target));
            checkDeclaredTransitive(source, graph, report);
        });
    }

    private static void checkDeclaredTransitive(String source, Map<String, Set<String>> graph, Consumer<String> report) {
        var allowed = allowedTransitive(source);
        var visited = new HashSet<String>();
        var reported = new HashSet<String>();
        Queue<List<String>> paths = new ArrayDeque<>();
        paths.add(List.of(source));
        while (!paths.isEmpty()) {
            List<String> path = paths.remove();
            String last = path.get(path.size() - 1);
            if (!visited.add(last)) {
                continue;
            }
            for (String target : graph.getOrDefault(last, Set.of()).stream().sorted().toList()) {
                var next = new java.util.ArrayList<>(path);
                next.add(target);
                if (next.size() > 2 && !allowed.contains(target) && reported.add(target)) {
                    report.accept("[TransitiveDependency] " + String.join(" -> ", next));
                }
                paths.add(next);
            }
        }
    }
}
