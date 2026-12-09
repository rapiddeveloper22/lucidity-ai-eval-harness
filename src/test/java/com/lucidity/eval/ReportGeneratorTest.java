package com.lucidity.eval;

import com.lucidity.eval.engine.EvalConfig;
import com.lucidity.eval.engine.EvaluationOrchestrator;
import com.lucidity.eval.engine.RegressionDiffEngine;
import com.lucidity.eval.engine.RegressionDiffEngine.ComparisonSummary;
import com.lucidity.eval.io.DatasetLoader;
import com.lucidity.eval.model.CaseEvalSummary;
import com.lucidity.eval.report.ReportGenerator;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The report is what a reviewer reads first, so the two labels that get confused must always be
 * rendered side by side: the dataset's expected verdict and the harness's actual verdict.
 */
class ReportGeneratorTest {

    private List<CaseEvalSummary> candidateResults() throws Exception {
        EvaluationOrchestrator orchestrator = new EvaluationOrchestrator(EvalConfig.defaults());
        return orchestrator.evaluateAll(DatasetLoader.loadCases("datasets/prompt_v2_candidate.json"));
    }

    private ComparisonSummary comparison() throws Exception {
        EvaluationOrchestrator orchestrator = new EvaluationOrchestrator(EvalConfig.defaults());
        List<CaseEvalSummary> v1 = orchestrator.evaluateAll(DatasetLoader.loadCases("datasets/prompt_v1_baseline.json"));
        List<CaseEvalSummary> v2 = orchestrator.evaluateAll(DatasetLoader.loadCases("datasets/prompt_v2_candidate.json"));
        return new RegressionDiffEngine().compare("prompt-v1", v1, "prompt-v2", v2);
    }

    @Test
    @DisplayName("Markdown report shows expected vs actual and labels the planned regression")
    void markdownExplainsPlannedRegression(@TempDir Path dir) throws Exception {
        ReportGenerator.writeReports(candidateResults(), comparison(), dir);

        String md = Files.readString(dir.resolve("evaluation-report.md"));

        assertTrue(md.contains("| Expected | Actual |"), "matrix must separate expected from actual");
        assertTrue(md.contains("Harness agreement with dataset labels:"), "report must state label agreement");
        assertTrue(md.contains("intended regression"), "the planned v2 regression must be labelled as intended");
        assertTrue(md.contains("EVAL-07"), "the regressed case must appear in the report");
        assertTrue(md.contains("Unlabelled changes to review"), "report must surface unexpected changes");
    }

    @Test
    @DisplayName("HTML report renders the same labels and intent column")
    void htmlExplainsPlannedRegression(@TempDir Path dir) throws Exception {
        ReportGenerator.writeReports(candidateResults(), comparison(), dir);

        Path html = dir.resolve("evaluation-report.html");
        assertTrue(Files.exists(html));
        String content = Files.readString(html);

        assertTrue(content.contains("Labels matched"));
        assertTrue(content.contains("<th>Intent</th>"));
        assertTrue(content.contains("intended regression"));
        assertTrue(content.contains("MATCH"));
        assertTrue(content.endsWith("</html>"));
    }

    @Test
    @DisplayName("Report can be generated for a single version with no comparison block")
    void reportWithoutComparisonStillRenders(@TempDir Path dir) throws Exception {
        ReportGenerator.writeReports(candidateResults(), null, dir);

        String md = Files.readString(dir.resolve("evaluation-report.md"));
        assertTrue(md.contains("## 1. Scenario Summary"));
        assertFalse(md.contains("## 2. Prompt / Model Version Comparison"),
                "no comparison section should appear when only one version is evaluated");
        assertTrue(Files.exists(dir.resolve("evaluation-report.html")));
    }
}
