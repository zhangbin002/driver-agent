package driveragent.governance;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

public final class GovernanceSelfTest {
    private static final String RUNTIME_PACKAGE = "package io.github.zhangbin002.driveragent.runtime\n";

    private GovernanceSelfTest() {
    }

    public static void main(String[] args) throws IOException {
        checkDeclaredGraphs();
        try (var kotlin = new KotlinSources()) {
            checkKotlinFixture(kotlin, "Accepted.kt", List.of());
            checkKotlinFixture(kotlin, "Rejected.kt", List.of(
                "[PackageOwnership]", "[ForbiddenImport] :runtime -> :adapter:vehicle-sim",
                "[ForbiddenImport] :runtime -> :application", "[UnownedImport]", "[Parameters] 7 exceeds 6",
                "[CyclomaticComplexity] 11 exceeds 10", "[Branches] 17 exceeds 12", "[Returns] 8 exceeds 6"));
            checkStatementThreshold(kotlin);
            checkReviewThreshold(kotlin);
            checkKotlinSyntax(kotlin);
        }
        System.out.println("Governance fixtures passed (direct, transitive, import, package, syntax, five metrics, review lines).");
    }

    private static void checkDeclaredGraphs() {
        var findings = new ArrayList<String>();
        Architecture.checkDeclaredGraph(Map.of(
            ":app", Set.of(":ui", ":application", ":adapter:vehicle-sim"),
            ":ui", Set.of(":ports"), ":application", Set.of(":runtime"), ":runtime", Set.of(":ports"),
            ":ports", Set.of(":domain"), ":adapter:vehicle-sim", Set.of(":protocol"),
            ":protocol", Set.of(":domain")), findings::add);
        expect(findings, List.of());
        Architecture.checkDeclaredGraph(Map.of(
            ":ui", Set.of(":ports"), ":ports", Set.of(":application"),
            ":application", Set.of(":runtime"), ":runtime", Set.of(":ports")), findings::add);
        expect(findings, List.of(
            "[DirectDependency] :ports -> :application", "[TransitiveDependency] :ui -> :ports -> :application",
            "[TransitiveDependency] :ports -> :application -> :runtime -> :ports",
            "[TransitiveDependency] :application -> :runtime -> :ports -> :application",
            "[TransitiveDependency] :runtime -> :ports -> :application",
            "[TransitiveDependency] :runtime -> :ports -> :application -> :runtime",
            "[TransitiveDependency] :ports -> :application -> :runtime",
            "[TransitiveDependency] :ui -> :ports -> :application -> :runtime"));
    }

    private static void checkKotlinFixture(KotlinSources kotlin, String name, List<String> expected) throws IOException {
        try (InputStream input = GovernanceSelfTest.class.getResourceAsStream("/fixtures/" + name)) {
            if (input == null) {
                throw new AssertionError("Missing Kotlin fixture " + name);
            }
            String text = new String(input.readAllBytes(), StandardCharsets.UTF_8);
            var report = analyze(kotlin, name, text);
            expect(report.errors(), expected);
            expect(report.reviews(), List.of());
        }
    }

    private static void checkStatementThreshold(KotlinSources kotlin) {
        var accepted = analyze(kotlin, "Statements.kt", RUNTIME_PACKAGE + "fun statements() {\n"
            + "    println(1); ".repeat(50) + "\n}\n");
        expect(accepted.errors(), List.of());
        var rejected = analyze(kotlin, "Statements.kt", RUNTIME_PACKAGE + "fun statements() {\n"
            + "    if (true) println(0)\n" + "    println(1); ".repeat(49) + "\n}\n");
        expect(rejected.errors(), List.of("[Statements] 51 exceeds 50"));
    }

    private static void checkReviewThreshold(KotlinSources kotlin) {
        String declaration = RUNTIME_PACKAGE + "fun review() {\n";
        var accepted = analyze(kotlin, "Review.kt", declaration + "\n".repeat(78) + "}\n");
        expect(accepted.reviews(), List.of());
        var reviewed = analyze(kotlin, "Review.kt", declaration + "\n".repeat(79) + "}\n");
        expect(reviewed.errors(), List.of());
        expect(reviewed.reviews(), List.of("[StructureReview] 81 physical lines"));
    }

    private static void checkKotlinSyntax(KotlinSources kotlin) {
        var report = analyze(kotlin, "Invalid.kt", RUNTIME_PACKAGE + "fun invalid(\n");
        if (report.errors().stream().noneMatch(error -> error.startsWith("Invalid.kt:3 [KotlinSyntax]"))) {
            throw new AssertionError("Missing syntax diagnostic: " + report.errors());
        }
    }

    private static Report analyze(KotlinSources kotlin, String name, String text) {
        var report = new Report(new ArrayList<>(), new ArrayList<>());
        var source = new SourceLocation(name, text);
        var file = kotlin.parse(name, text, source, report.errors()::add);
        SourceArchitecture.checkKotlin(":runtime", file, source, report.errors()::add);
        KotlinStructure.check(file, source, report.errors()::add, report.reviews()::add);
        return report;
    }

    private static void expect(List<String> findings, List<String> expected) {
        var unmatched = new ArrayList<>(findings);
        for (String suffix : expected.stream().sorted(java.util.Comparator.comparingInt(String::length).reversed()).toList()) {
            var match = unmatched.stream().filter(finding -> finding.contains(suffix)).findFirst();
            if (match.isEmpty()) {
                throw new AssertionError("Missing diagnostic '" + suffix + "' in " + findings);
            }
            unmatched.remove(match.get());
        }
        if (!unmatched.isEmpty() || findings.size() != expected.size()) {
            throw new AssertionError("Expected " + expected + " but got " + findings);
        }
    }

    private record Report(List<String> errors, List<String> reviews) {
    }
}
