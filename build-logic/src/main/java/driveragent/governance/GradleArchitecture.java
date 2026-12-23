package driveragent.governance;

import org.gradle.api.Project;
import org.gradle.api.artifacts.Configuration;
import org.gradle.api.artifacts.ProjectDependency;
import org.gradle.api.artifacts.component.ComponentIdentifier;
import org.gradle.api.artifacts.component.ProjectComponentIdentifier;
import org.gradle.api.artifacts.result.DependencyResult;
import org.gradle.api.artifacts.result.ResolvedDependencyResult;
import org.gradle.api.artifacts.result.ResolvedVariantResult;
import org.gradle.api.artifacts.result.UnresolvedDependencyResult;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Queue;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.function.Consumer;

final class GradleArchitecture {
    private GradleArchitecture() {
    }

    static void check(Set<Project> projects, Consumer<String> report) {
        var graph = new TreeMap<String, Set<String>>();
        for (Project project : projects) {
            graph.put(project.getPath(), declaredTargets(project));
        }
        Architecture.checkDeclaredGraph(graph, report);
        // A broken declaration can prevent resolution altogether. Preserve its actionable graph diagnostics.
        boolean modulesValid = checkModules(graph.keySet(), report);
        boolean declaredEdgesValid = graph.entrySet().stream()
            .allMatch(entry -> Architecture.allowedDirect(entry.getKey()).containsAll(entry.getValue()));
        if (modulesValid && declaredEdgesValid) {
            checkClasspaths(projects, report);
        }
    }

    private static boolean checkModules(Set<String> actual, Consumer<String> report) {
        var missing = new TreeSet<>(Architecture.modules());
        missing.removeAll(actual);
        missing.forEach(path -> report.accept("[MissingProject] " + path));
        var unknown = new TreeSet<>(actual);
        unknown.removeAll(Architecture.modules());
        unknown.remove(Architecture.ADAPTER_CONTAINER);
        unknown.remove(":");
        unknown.forEach(path -> report.accept("[UnapprovedProject] " + path));
        return missing.isEmpty() && unknown.isEmpty();
    }

    private static Set<String> declaredTargets(Project project) {
        var targets = new TreeSet<String>();
        for (Configuration configuration : project.getConfigurations()) {
            for (ProjectDependency dependency : configuration.getDependencies().withType(ProjectDependency.class)) {
                String target = dependency.getDependencyProject().getPath();
                if (!project.getPath().equals(target) || !isAndroidTestClasspath(project, configuration)) {
                    targets.add(target);
                }
            }
        }
        return targets;
    }

    private static void checkClasspaths(Set<Project> projects, Consumer<String> report) {
        for (Project project : projects) {
            for (Configuration configuration : project.getConfigurations()) {
                if (isClasspath(configuration)) {
                    checkClasspath(project.getPath(), configuration, isAndroidTestClasspath(project, configuration), report);
                }
            }
        }
    }

    private static boolean isClasspath(Configuration configuration) {
        // JVM and Android use these names for the classpaths that actually compile and run code.
        return configuration.isCanBeResolved()
            && configuration.getName().matches("(?:.*[Cc]ompile|.*[Rr]untime)Classpath");
    }

    private static boolean isAndroidTestClasspath(Project project, Configuration configuration) {
        // AGP 8.7 adds the tested component directly to these variant classpaths.
        return (project.getPluginManager().hasPlugin("com.android.application")
            || project.getPluginManager().hasPlugin("com.android.library"))
            && configuration.getName().matches(".+(?:UnitTest|AndroidTest)(?:Compile|Runtime)Classpath");
    }

    private static void checkClasspath(String source, Configuration configuration, boolean androidTestClasspath,
                                       Consumer<String> report) {
        var root = configuration.getIncoming().getResolutionResult().getRoot();
        var findings = new LinkedHashSet<String>();
        var position = source + " [" + configuration.getName() + "]";
        var allowed = Architecture.allowedTransitive(source);
        var visited = new HashSet<Variant>();
        Queue<GraphEdge> pending = new ArrayDeque<>();
        enqueue(root.getDependencies(), List.of(source), pending);
        while (!pending.isEmpty()) {
            GraphEdge edge = pending.remove();
            if (edge.dependency() instanceof UnresolvedDependencyResult unresolved) {
                findings.add("[ClasspathResolution] " + position + " cannot resolve "
                    + unresolved.getRequested().getDisplayName() + " (" + unresolved.getFailure().getMessage() + ")");
            } else if (edge.dependency() instanceof ResolvedDependencyResult resolved) {
                var selected = resolved.getSelected();
                var variant = resolved.getResolvedVariant();
                boolean testedComponent = androidTestClasspath && edge.path().size() == 1
                    && selected.getId() instanceof ProjectComponentIdentifier target
                    && target.getBuild().isCurrentBuild() && target.getProjectPath().equals(source);
                List<String> path = edge.path();
                if (!testedComponent) {
                    checkResolvedEdge(source, position, allowed, path, resolved, findings::add);
                    path = extend(path, selected.getId());
                }
                if (visited.add(new Variant(selected.getId(), variant))) {
                    enqueue(selected.getDependenciesForVariant(variant), path, pending);
                }
            }
        }
        findings.forEach(report);
    }

    private static void checkResolvedEdge(String source, String position, Set<String> allowed,
                                          List<String> path, ResolvedDependencyResult dependency,
                                          Consumer<String> report) {
        if (!(dependency.getSelected().getId() instanceof ProjectComponentIdentifier target)) {
            return;
        }
        boolean direct = path.size() == 1;
        Set<String> allowedTargets = direct ? Architecture.allowedDirect(source) : allowed;
        if (!target.getBuild().isCurrentBuild() || !allowedTargets.contains(target.getProjectPath())) {
            String rule = direct ? "ResolvedDirectDependency" : "ResolvedTransitiveDependency";
            report.accept("[" + rule + "] " + position + " " + String.join(" -> ", extend(path, target)));
        }
    }

    private static void enqueue(Iterable<? extends DependencyResult> dependencies, List<String> path,
                                Queue<GraphEdge> pending) {
        for (DependencyResult dependency : dependencies) {
            if (!dependency.isConstraint()) {
                pending.add(new GraphEdge(dependency, path));
            }
        }
    }

    private static List<String> extend(List<String> path, ComponentIdentifier target) {
        var next = new ArrayList<>(path);
        next.add(target instanceof ProjectComponentIdentifier project && project.getBuild().isCurrentBuild()
            ? project.getProjectPath() : target.getDisplayName());
        return next;
    }

    private record GraphEdge(DependencyResult dependency, List<String> path) {
    }

    private record Variant(ComponentIdentifier component, ResolvedVariantResult variant) {
    }
}
