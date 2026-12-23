package driveragent.governance;

import org.jetbrains.kotlin.com.intellij.psi.PsiElement;
import org.jetbrains.kotlin.com.intellij.psi.PsiRecursiveElementWalkingVisitor;
import org.jetbrains.kotlin.lexer.KtTokens;
import org.jetbrains.kotlin.psi.KtAnonymousInitializer;
import org.jetbrains.kotlin.psi.KtBinaryExpression;
import org.jetbrains.kotlin.psi.KtBlockExpression;
import org.jetbrains.kotlin.psi.KtCatchClause;
import org.jetbrains.kotlin.psi.KtConstructor;
import org.jetbrains.kotlin.psi.KtContainerNodeForControlStructureBody;
import org.jetbrains.kotlin.psi.KtDeclarationWithBody;
import org.jetbrains.kotlin.psi.KtExpression;
import org.jetbrains.kotlin.psi.KtFile;
import org.jetbrains.kotlin.psi.KtIfExpression;
import org.jetbrains.kotlin.psi.KtLambdaExpression;
import org.jetbrains.kotlin.psi.KtLoopExpression;
import org.jetbrains.kotlin.psi.KtNamedFunction;
import org.jetbrains.kotlin.psi.KtPropertyAccessor;
import org.jetbrains.kotlin.psi.KtReturnExpression;
import org.jetbrains.kotlin.psi.KtSafeQualifiedExpression;
import org.jetbrains.kotlin.psi.KtWhenEntry;

import java.util.function.Consumer;

final class KotlinStructure {
    private KotlinStructure() {
    }

    static void check(KtFile file, SourceLocation source, Consumer<String> errors, Consumer<String> reviews) {
        file.accept(new PsiRecursiveElementWalkingVisitor() {
            @Override
            public void visitElement(PsiElement element) {
                if (element instanceof KtNamedFunction || element instanceof KtConstructor<?>
                    || element instanceof KtPropertyAccessor) {
                    var declaration = (KtDeclarationWithBody) element;
                    checkBody(element, declaration.getBodyExpression(), declaration.getValueParameters().size(),
                        declarationName(declaration), source, errors, reviews);
                } else if (element instanceof KtAnonymousInitializer initializer) {
                    checkBody(element, initializer.getBody(), 0, "init", source, errors, reviews);
                } else if (element instanceof KtLambdaExpression lambda) {
                    checkBody(element, lambda.getBodyExpression(), lambda.getValueParameters().size(),
                        "lambda", source, errors, reviews);
                }
                super.visitElement(element);
            }
        });
    }

    private static String declarationName(KtDeclarationWithBody declaration) {
        if (declaration instanceof KtPropertyAccessor accessor) {
            return accessor.getProperty().getName() + (accessor.isGetter() ? ".get" : ".set");
        }
        if (declaration instanceof KtConstructor<?>) {
            return "constructor";
        }
        return declaration.getName() == null ? "anonymous function" : declaration.getName();
    }

    private static void checkBody(PsiElement declaration, KtExpression body, int parameters, String name,
                                  SourceLocation source, Consumer<String> errors, Consumer<String> reviews) {
        String location = source.at(declaration.getTextRange().getStartOffset()) + " " + name;
        limit(parameters, 6, "Parameters", location, errors);
        if (body != null) {
            var metrics = new Metrics();
            metrics.statements = body instanceof KtBlockExpression ? 0 : 1;
            body.accept(metrics);
            limit(metrics.complexity, 10, "CyclomaticComplexity", location, errors);
            limit(metrics.branches, 12, "Branches", location, errors);
            limit(metrics.statements, 50, "Statements", location, errors);
            limit(metrics.returns, 6, "Returns", location, errors);
        }
        int lines = source.line(declaration.getTextRange().getEndOffset() - 1)
            - source.line(declaration.getTextRange().getStartOffset()) + 1;
        if (lines > 80) {
            reviews.accept(location + " [StructureReview] " + lines
                + " physical lines (review above 80). Extract responsibilities before adding business branches.");
        }
    }

    private static void limit(int value, int maximum, String rule, String location, Consumer<String> errors) {
        if (value > maximum) {
            errors.accept(location + " [" + rule + "] " + value + " exceeds " + maximum);
        }
    }

    private static final class Metrics extends PsiRecursiveElementWalkingVisitor {
        private int complexity = 1;
        private int branches;
        private int statements;
        private int returns;

        @Override
        public void visitElement(PsiElement element) {
            // Local functions and class members own their metrics. Lambda bodies also count toward their enclosing body.
            if (element instanceof KtNamedFunction || element instanceof KtConstructor<?>
                || element instanceof KtPropertyAccessor || element instanceof KtAnonymousInitializer) {
                return;
            }
            countControlFlow(element);
            countStatement(element);
            super.visitElement(element);
        }

        private void countControlFlow(PsiElement element) {
            if (element instanceof KtIfExpression conditional) {
                complexity++;
                branches += conditional.getElse() != null && !(conditional.getElse() instanceof KtIfExpression) ? 2 : 1;
            } else if (element instanceof KtLoopExpression || element instanceof KtCatchClause) {
                complexity++;
                branches++;
            } else if (element instanceof KtWhenEntry entry) {
                branches++;
                if (!entry.isElse()) {
                    complexity += entry.getConditions().length;
                }
            } else if (element instanceof KtSafeQualifiedExpression) {
                complexity++;
            } else if (element instanceof KtBinaryExpression binary) {
                var operator = binary.getOperationToken();
                if (operator == KtTokens.ANDAND || operator == KtTokens.OROR || operator == KtTokens.ELVIS) {
                    complexity++;
                }
            } else if (element instanceof KtReturnExpression) {
                returns++;
            }
        }

        private void countStatement(PsiElement element) {
            if (element instanceof KtBlockExpression block) {
                statements += block.getStatements().size();
            } else if (element instanceof KtWhenEntry entry) {
                countUnbraced(entry.getExpression());
            } else if (element instanceof KtContainerNodeForControlStructureBody body) {
                countUnbraced(body.getExpression());
            }
        }

        private void countUnbraced(KtExpression expression) {
            if (expression != null && !(expression instanceof KtBlockExpression)) {
                statements++;
            }
        }
    }
}
