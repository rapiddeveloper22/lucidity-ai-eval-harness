package com.lucidity.eval;

import com.lucidity.eval.engine.EvalConfig;
import com.lucidity.eval.engine.EvaluationOrchestrator;
import com.lucidity.eval.engine.RegressionDiffEngine;
import com.lucidity.eval.engine.RegressionDiffEngine.ComparisonSummary;
import com.lucidity.eval.io.DatasetLoader;
import com.lucidity.eval.model.CaseEvalSummary;
import com.lucidity.eval.model.EvalCase;
import com.lucidity.eval.report.ReportGenerator;

import java.nio.file.Path;
import java.util.List;

public class EvalCliMain {

    public static void main(String[] args) throws Exception {
        String baselinePath = args.length > 0 ? args[0] : "datasets/prompt_v1_baseline.json";
        String candidatePath = args.length > 1 ? args[1] : "datasets/prompt_v2_candidate.json";
        Path reportDir = Path.of(args.length > 2 ? args[2] : "reports");

        EvaluationOrchestrator orchestrator = new EvaluationOrchestrator(EvalConfig.defaults());
        RegressionDiffEngine diffEngine = new RegressionDiffEngine();

        List<EvalCase> baselineCases = DatasetLoader.loadCases(baselinePath);
        List<CaseEvalSummary> baselineResults = orchestrator.evaluateAll(baselineCases);

        ComparisonSummary comparison = null;
        List<CaseEvalSummary> primaryResults = baselineResults;

        if (candidatePath != null && !candidatePath.isBlank()) {
            List<EvalCase> candidateCases = DatasetLoader.loadCases(candidatePath);
            List<CaseEvalSummary> candidateResults = orchestrator.evaluateAll(candidateCases);
            comparison = diffEngine.compare("prompt-v1 (baseline)", baselineResults, "prompt-v2 (candidate)", candidateResults);
            primaryResults = candidateResults;
        }

        ReportGenerator.writeReports(primaryResults, comparison, reportDir);

        long matching = primaryResults.stream().filter(CaseEvalSummary::matchesExpectation).count();

        System.out.println("==========================================================================");
        System.out.println(" LUCIDITY AI EVALUATION HARNESS - EXECUTION SUMMARY");
        System.out.println("==========================================================================");
        System.out.printf("%-9s %-11s %-9s %-11s %6s %-6s %s%n",
                "CASE", "SLICE", "EXPECTED", "ACTUAL", "SCORE", "MATCH", "TITLE");
        System.out.println("--------------------------------------------------------------------------");
        for (CaseEvalSummary s : primaryResults) {
            System.out.printf("%-9s %-11s %-9s %-11s %6.1f %-6s %s%n",
                    s.caseId(), s.slice(), s.expectedVerdict(), s.aggregatedVerdict(),
                    s.averageQualityScore(), s.matchesExpectation() ? "yes" : "NO", s.title());
        }
        System.out.println("--------------------------------------------------------------------------");
        System.out.printf("Cases: %d | Labels matched: %d/%d%n", primaryResults.size(), matching, primaryResults.size());

        if (comparison != null) {
            System.out.printf("Version Diff (%s -> %s): Pass Rate %.1f%% -> %.1f%% | Regressions: %d | Improvements: %d%n",
                    comparison.baselineLabel(), comparison.candidateLabel(),
                    comparison.baselinePassRate(), comparison.candidatePassRate(),
                    comparison.regressionsCount(), comparison.improvementsCount());
            System.out.printf("Change intent: %d labelled (intended) change(s), %d unlabelled change(s) to review%n",
                    comparison.intendedChangesCount(), comparison.unintendedChangesCount());
            comparison.diffs().stream()
                    .filter(d -> d.isIntended() && !d.statusChange().startsWith("UNCHANGED"))
                    .forEach(d -> System.out.printf("   planned: %s %s -> %s (%s)%n",
                            d.caseId(), d.baselineVerdict(), d.candidateVerdict(), d.changeIntent()));
        }
        System.out.println("==========================================================================");
        System.out.println("Reports written to: " + reportDir.toAbsolutePath());

        if (comparison != null && comparison.unintendedChangesCount() > 0) {
            System.out.println("NOTE: Unlabelled verdict changes detected - check reports/evaluation-report.html.");
        }
    }
}
