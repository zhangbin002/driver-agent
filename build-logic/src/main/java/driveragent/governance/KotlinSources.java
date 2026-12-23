package driveragent.governance;

import org.jetbrains.kotlin.cli.common.CLIConfigurationKeys;
import org.jetbrains.kotlin.cli.common.messages.MessageCollector;
import org.jetbrains.kotlin.cli.jvm.compiler.EnvironmentConfigFiles;
import org.jetbrains.kotlin.cli.jvm.compiler.KotlinCoreEnvironment;
import org.jetbrains.kotlin.com.intellij.openapi.Disposable;
import org.jetbrains.kotlin.com.intellij.openapi.util.Disposer;
import org.jetbrains.kotlin.com.intellij.psi.PsiErrorElement;
import org.jetbrains.kotlin.com.intellij.psi.util.PsiTreeUtil;
import org.jetbrains.kotlin.config.CompilerConfiguration;
import org.jetbrains.kotlin.psi.KtFile;
import org.jetbrains.kotlin.psi.KtPsiFactory;

import java.util.function.Consumer;

final class KotlinSources implements AutoCloseable {
    private final Disposable disposable = Disposer.newDisposable();
    private final KtPsiFactory factory;

    KotlinSources() {
        var configuration = new CompilerConfiguration();
        configuration.put(CLIConfigurationKeys.MESSAGE_COLLECTOR_KEY, MessageCollector.Companion.getNONE());
        try {
            var environment = KotlinCoreEnvironment.createForProduction(disposable, configuration,
                EnvironmentConfigFiles.JVM_CONFIG_FILES);
            factory = new KtPsiFactory(environment.getProject(), false);
        } catch (RuntimeException | Error failure) {
            close();
            throw failure;
        }
    }

    KtFile parse(String path, String text, SourceLocation source, Consumer<String> report) {
        KtFile file = factory.createFile(path, text);
        for (PsiErrorElement error : PsiTreeUtil.findChildrenOfType(file, PsiErrorElement.class)) {
            report.accept(source.at(error.getTextOffset()) + " [KotlinSyntax] " + error.getErrorDescription());
        }
        return file;
    }

    @Override
    public void close() {
        Disposer.dispose(disposable);
    }
}
