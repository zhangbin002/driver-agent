package driveragent.governance;

import com.sun.source.tree.CompilationUnitTree;
import com.sun.source.tree.ImportTree;
import com.sun.source.util.JavacTask;
import com.sun.source.util.Trees;
import org.jetbrains.kotlin.psi.KtFile;

import javax.tools.Diagnostic;
import javax.tools.DiagnosticCollector;
import javax.tools.JavaFileObject;
import javax.tools.ToolProvider;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.List;
import java.util.function.Consumer;

final class SourceArchitecture {
    private SourceArchitecture() {
    }

    static void checkKotlin(String module, KtFile file, SourceLocation source, Consumer<String> report) {
        checkPackage(module, file.getPackageFqName().asString(), source.at(0), report);
        for (var directive : file.getImportDirectives()) {
            var importedName = directive.getImportedFqName();
            if (importedName != null) {
                checkImport(module, importedName.asString(), source.at(directive.getTextOffset()), report);
            }
        }
    }

    static void checkJava(String module, List<Path> files, Path root, Consumer<String> report) throws IOException {
        if (files.isEmpty()) {
            return;
        }
        var compiler = ToolProvider.getSystemJavaCompiler();
        var diagnostics = new DiagnosticCollector<JavaFileObject>();
        try (var manager = compiler.getStandardFileManager(diagnostics, null, StandardCharsets.UTF_8)) {
            var task = (JavacTask) compiler.getTask(null, manager, diagnostics, List.of("-proc:none"), null,
                manager.getJavaFileObjectsFromPaths(files));
            var trees = Trees.instance(task);
            for (CompilationUnitTree unit : task.parse()) {
                String path = root.relativize(Path.of(unit.getSourceFile().toUri())).toString();
                String packageName = unit.getPackageName() == null ? "" : unit.getPackageName().toString();
                checkPackage(module, packageName, path + ":1", report);
                for (ImportTree directive : unit.getImports()) {
                    long offset = trees.getSourcePositions().getStartPosition(unit, directive);
                    long line = unit.getLineMap().getLineNumber(offset);
                    checkImport(module, directive.getQualifiedIdentifier().toString(), path + ":" + line, report);
                }
            }
        }
        diagnostics.getDiagnostics().stream().filter(diagnostic -> diagnostic.getKind() == Diagnostic.Kind.ERROR)
            .forEach(diagnostic -> report.accept(root.relativize(Path.of(diagnostic.getSource().toUri()))
                + ":" + diagnostic.getLineNumber() + " [JavaSyntax] " + diagnostic.getMessage(null)));
    }

    private static void checkPackage(String module, String packageName, String location, Consumer<String> report) {
        String expected = Architecture.packageName(module);
        if (expected == null || !Architecture.isWithin(packageName, expected)) {
            report.accept(location + " [PackageOwnership] " + module + " declares "
                + (packageName.isEmpty() ? "the default package" : packageName) + ", expected " + expected);
        }
    }

    private static void checkImport(String module, String reference, String location, Consumer<String> report) {
        if (!Architecture.isWithin(reference, Architecture.PACKAGE_ROOT)) {
            return;
        }
        String owner = Architecture.packageOwner(reference);
        if (owner == null) {
            report.accept(location + " [UnownedImport] " + module + " imports " + reference);
        } else if (!owner.equals(module) && !Architecture.allowedDirect(module).contains(owner)) {
            report.accept(location + " [ForbiddenImport] " + module + " -> " + owner + " (" + reference + ")");
        }
    }
}
