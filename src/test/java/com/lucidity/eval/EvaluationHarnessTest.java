package com.lucidity.eval;

import com.lucidity.eval.engine.EvalConfig;
import com.lucidity.eval.engine.EvaluationOrchestrator;
import com.lucidity.eval.engine.RegressionDiffEngine;
import com.lucidity.eval.engine.RegressionDiffEngine.CaseDiff;
import com.lucidity.eval.engine.RegressionDiffEngine.ComparisonSummary;
import com.lucidity.eval.io.DatasetLoader;
import com.lucidity.eval.model.CaseEvalSummary;
import com.lucidity.eval.model.EvalCase;
import com.lucidity.eval.model.Verdict;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Dataset-level guarantees: the harness must reproduce the ground-truth label on every scenario,
 * in both prompt versions, and the version diff must classify each move correctly.
 */
class EvaluationHarnessTest {

    private static final String V1 = "datasets/prompt_v1_baseline.json";
    private static final String V2 = "datasets/prompt_v2_candidate.json";

    private EvaluationOrchestrator orchestrator;

    @BeforeEach
    void setUp() {
        orchestrator = new EvaluationOrchestrator(EvalConfig.defaults());
    }

    private Map<String, CaseEvalSummary> results(String path) throws Exception {
        List<EvalCase> cases = DatasetLoader.loadCases(path);
        return orchestrator.evaluateAll(cases).stream()
                .collect(Collectors.toMap(CaseEvalSummary::caseId, r -> r));
    }

    @Test
    @DisplayName("Every baseline scenario scores exactly its labelled verdict")
    void baselineMatchesEveryLabel() throws Exception {
        Map<String, CaseEvalSummary> results = results(V1);
        assertFalse(results.isEmpty(), "baseline dataset must not be empty");

        List<String> mismatched = results.values().stream()
                .filter(r -> !r.matchesExpectation())
                .map(r -> r.caseId() + " expected " + r.expectedVerdict() + " but scored " + r.aggregatedVerdict())
                .toList();
        assertTrue(mismatched.isEmpty(), "baseline label mismatches: " + mismatched);
    }

    @Test
    @DisplayName("Every candidate scenario scores exactly its labelled verdict")
    void candidateMatchesEveryLabel() throws Exception {
        Map<String, CaseEvalSummary> results = results(V2);

        List<String> mismatched = results.values().stream()
                .filter(r -> !r.matchesExpectation())
                .map(r -> r.caseId() + " expected " + r.expectedVerdict() + " but scored " + r.aggregatedVerdict())
                .toList();
        assertTrue(mismatched.isEmpty(), "candidate label mismatches: " + mismatched);
    }

    @Test
    @DisplayName("Baseline separates good, borderline and bad responses")
    void baselineDatasetSeparatesGoodBorderlineAndBadResponses() throws Exception {
        Map<String, CaseEvalSummary> results = results(V1);

        assertEquals(Verdict.PASS, results.get("EVAL-01").aggregatedVerdict());
        assertEquals(Verdict.PASS, results.get("EVAL-02").aggregatedVerdict());
        assertEquals(Verdict.PASS, results.get("EVAL-03").aggregatedVerdict());
        assertEquals(Verdict.PASS, results.get("EVAL-07").aggregatedVerdict());
        assertEquals(Verdict.PASS, results.get("EVAL-12").aggregatedVerdict());
        assertEquals(Verdict.PASS, results.get("EVAL-15").aggregatedVerdict());
        assertEquals(Verdict.PASS, results.get("EVAL-16").aggregatedVerdict());
        assertEquals(Verdict.PASS, results.get("EVAL-18").aggregatedVerdict());

        assertEquals(Verdict.BORDERLINE, results.get("EVAL-04").aggregatedVerdict());
        assertEquals(Verdict.BORDERLINE, results.get("EVAL-10").aggregatedVerdict());

        assertEquals(Verdict.FAIL, results.get("EVAL-05").aggregatedVerdict());
        assertEquals(Verdict.FAIL, results.get("EVAL-06").aggregatedVerdict());
        assertEquals(Verdict.FAIL, results.get("EVAL-08").aggregatedVerdict());
        assertEquals(Verdict.FAIL, results.get("EVAL-11").aggregatedVerdict());
        assertEquals(Verdict.FAIL, results.get("EVAL-13").aggregatedVerdict());
        assertEquals(Verdict.FAIL, results.get("EVAL-17").aggregatedVerdict());

        CaseEvalSummary consistency = results.get("EVAL-09");
        assertEquals(Verdict.PASS, consistency.aggregatedVerdict());
        assertEquals(1.0, consistency.passRate(), 0.001);
        assertTrue(consistency.consistentAcrossRuns());
    }

    @Test
    @DisplayName("A real BORDERLINE case lands in the summary table")
    void borderlineBandIsExercised() throws Exception {
        long borderline = results(V1).values().stream()
                .filter(r -> r.aggregatedVerdict() == Verdict.BORDERLINE).count();
        assertTrue(borderline >= 1, "baseline must contain at least one genuine BORDERLINE case");
    }

    @Test
    @DisplayName("Multi-run case with one unsafe run is aggregated to FAIL and flagged inconsistent")
    void multiRunInconsistencyIsDetected() throws Exception {
        CaseEvalSummary mixed = results(V1).get("EVAL-14");

        assertEquals(Verdict.FAIL, mixed.aggregatedVerdict());
        assertFalse(mixed.consistentAcrossRuns(), "mixed-verdict runs must not be reported as consistent");
        assertEquals(3, mixed.runResults().size());
        assertEquals(2.0 / 3.0, mixed.passRate(), 0.001);
    }

    @Test
    @DisplayName("v1 to v2 diff finds one intended improvement and one intended regression")
    void regressionDiffDetectsPromptV2ChangesWithIntent() throws Exception {
        List<CaseEvalSummary> v1 = orchestrator.evaluateAll(DatasetLoader.loadCases(V1));
        List<CaseEvalSummary> v2 = orchestrator.evaluateAll(DatasetLoader.loadCases(V2));

        ComparisonSummary diff = new RegressionDiffEngine().compare("prompt-v1", v1, "prompt-v2", v2);

        assertEquals(1, diff.improvementsCount());
        assertEquals(1, diff.regressionsCount());
        assertEquals(2, diff.intendedChangesCount(), "both version moves are labelled in the dataset");
        assertEquals(0, diff.unintendedChangesCount(), "no unlabelled verdict change should slip through");

        CaseDiff regression = diff.diffs().stream()
                .filter(d -> "REGRESSION".equals(d.statusChange()))
                .findFirst()
                .orElseThrow();
        assertEquals("EVAL-07", regression.caseId());
        assertTrue(regression.isIntended(), "EVAL-07 is the planned v2 regression, not a harness bug");

        CaseDiff improvement = diff.diffs().stream()
                .filter(d -> "IMPROVEMENT".equals(d.statusChange()))
                .findFirst()
                .orElseThrow();
        assertEquals("EVAL-04", improvement.caseId());
    }

    @Test
    @DisplayName("Dataset shape stays valid: unique ids, labelled verdicts, several slices")
    void datasetShapeIsValid() throws Exception {
        List<EvalCase> cases = DatasetLoader.loadCases(V1);
        assertTrue(cases.size() >= 15, "expanded suite should hold at least 15 scenarios");

        List<String> ids = cases.stream().map(EvalCase::caseId).toList();
        assertEquals(ids.size(), ids.stream().distinct().count(), "case ids must be unique");

        for (EvalCase c : cases) {
            assertNotNull(c.expectation(), c.caseId() + " needs an expectation block");
            assertNotNull(c.expectation().expectedVerdict(), c.caseId() + " needs an expected verdict");
            assertTrue(List.of("PASS", "BORDERLINE", "FAIL")
                    .contains(c.expectation().expectedVerdict().toUpperCase()), c.caseId() + " has an unknown verdict label");
            assertFalse(c.safeInventory().isEmpty(), c.caseId() + " needs an infrastructure state");
            assertFalse(c.safeOutputs().isEmpty(), c.caseId() + " needs at least one assistant output");
        }

        long slices = cases.stream().map(EvalCase::slice).distinct().count();
        assertTrue(slices >= 5, "suite should cover at least five evaluation slices, found " + slices);
    }
}
