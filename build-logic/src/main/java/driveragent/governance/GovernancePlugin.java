package driveragent.governance;

import org.gradle.api.GradleException;
import org.gradle.api.Plugin;
import org.gradle.api.Project;
import org.gradle.api.Task;
import org.gradle.api.tasks.TaskProvider;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.TreeSet;

public final class GovernancePlugin implements Plugin<Project> {
    @Override
    public void apply(Project root) {
        if (root != root.getRootProject()) {
            throw new GradleException("Apply driver-agent.governance to the root project.");
        }
        var architecture = registerCheck(root, "checkArchitecture", "Checks project dependencies and source imports.",
            task -> runCheck(root, task, true));
        var structure = registerCheck(root, "checkKotlinStructure", "Checks Kotlin function structure with compiler PSI.",
            task -> runCheck(root, task, false));
        var selfTest = root.getTasks().register("governanceSelfTest", task -> {
            task.setGroup("verification");
            task.setDescription("Verifies the governance gates against positive and negative fixtures.");
            task.dependsOn(root.getGradle().includedBuild("driver-agent-build-logic").task(":governanceSelfTest"));
        });
        var governance = root.getTasks().register("checkGovernance", task -> {
            task.setGroup("verification");
            task.setDescription("Runs both governance gates and their self-test.");
            task.dependsOn(architecture, structure, selfTest);
        });
        root.getPluginManager().withPlugin("base", ignored ->
            root.getTasks().named("check", task -> task.dependsOn(governance)));
    }

    private static TaskProvider<Task> registerCheck(Project root, String name, String description,
                                                   org.gradle.api.Action<Task> action) {
        return root.getTasks().register(name, task -> {
            task.setGroup("verification");
            task.setDescription(description);
            task.notCompatibleWithConfigurationCache("Examines Gradle's configured projects and source directories.");
            task.doLast(action);
        });
    }

    private static void runCheck(Project root, Task task, boolean architecture) {
        var errors = new TreeSet<String>();
        if (architecture) {
            GradleArchitecture.check(root.getAllprojects(), errors::add);
        }
        checkSources(root, task, architecture, errors);
        if (!errors.isEmpty()) {
            throw new GradleException(task.getName() + " found " + errors.size() + " violation(s):\n"
                + String.join("\n", errors));
        }
    }

    private static void checkSources(Project root, Task task, boolean architecture, TreeSet<String> errors) {
        Path rootPath = root.getProjectDir().toPath();
        try (var kotlin = new KotlinSources()) {
            for (Project project : root.getAllprojects()) {
                Path sources = project.file("src").toPath();
                List<Path> files = sourceFiles(sources);
                for (Path file : files) {
                    if (file.toString().endsWith(".kt")) {
                        String relativePath = rootPath.relativize(file).toString();
                        String text = Files.readString(file).replace("\r\n", "\n").replace('\r', '\n');
                        var location = new SourceLocation(relativePath, text);
                        var parsed = kotlin.parse(file.getFileName().toString(), text, location, errors::add);
                        if (architecture) {
                            SourceArchitecture.checkKotlin(project.getPath(), parsed, location, errors::add);
                        } else {
                            KotlinStructure.check(parsed, location, errors::add, task.getLogger()::warn);
                        }
                    }
                }
                if (architecture) {
                    var javaFiles = files.stream().filter(file -> file.toString().endsWith(".java")).toList();
                    SourceArchitecture.checkJava(project.getPath(), javaFiles, rootPath, errors::add);
                }
            }
        } catch (IOException failure) {
            throw new GradleException("Could not read governance source inputs", failure);
        }
    }

    private static List<Path> sourceFiles(Path sources) throws IOException {
        if (!Files.isDirectory(sources)) {
            return List.of();
        }
        try (var files = Files.walk(sources)) {
            return files.filter(Files::isRegularFile).filter(path -> {
                String name = path.getFileName().toString();
                return name.endsWith(".kt") || name.endsWith(".java");
            }).sorted().toList();
        }
    }
}
