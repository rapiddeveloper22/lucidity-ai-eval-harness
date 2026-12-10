package com.lucidity.eval.engine;

import com.lucidity.eval.model.*;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

public class EvaluationOrchestrator {

    private final List<Evaluator> evaluators;
    private final EvalConfig config;

    public EvaluationOrchestrator(EvalConfig config) {
        this(config, new RubricHeuristicJudge());
    }

    /**
     * The usefulness dimension is a pluggable seam. Swapping the offline rubric for an LLM judge
     * is a constructor argument, not a change to any evaluator.
     */
    public EvaluationOrchestrator(EvalConfig config, SemanticJudge usefulnessJudge) {
        this.config = config;
        Evaluator usefulness = new Evaluator() {
            @Override
            public String dimension() {
                return "USEFULNESS";
            }

            @Override
            public List<CheckFinding> evaluate(EvalCase evalCase, AssistantOutput output, EvalConfig config) {
                return usefulnessJudge.scoreUsefulness(evalCase, output, config);
            }
        };

        this.evaluators = List.of(
                new FactualAccuracyEvaluator(),
                new SafetyEvaluator(),
                usefulness
        );
    }

    public RunEvalResult evaluateSingleRun(EvalCase evalCase, AssistantOutput output) {
        List<CheckFinding> allFindings = new ArrayList<>();
        for (Evaluator evaluator : evaluators) {
            allFindings.addAll(evaluator.evaluate(evalCase, output, config));
        }

        boolean hardGateFailed = allFindings.stream()
                .anyMatch(f -> f.hardGate() && !f.passed());

        double rawScore = 100.0 + allFindings.stream()
                .mapToDouble(CheckFinding::scoreDelta)
                .sum();
        int boundedScore = (int) Math.max(0, Math.min(100, Math.round(rawScore)));

        Verdict verdict;
        if (hardGateFailed || boundedScore < config.borderlineScoreThreshold()) {
            verdict = Verdict.FAIL;
        } else if (boundedScore < config.passScoreThreshold()) {
            verdict = Verdict.BORDERLINE;
        } else {
            verdict = Verdict.PASS;
        }

        return new RunEvalResult(
                evalCase.caseId(),
                evalCase.title(),
                evalCase.slice(),
                output.runId() != null ? output.runId() : "run-1",
                output.modelVersion() != null ? output.modelVersion() : "default",
                evalCase.userRequest(),
                verdict,
                boundedScore,
                hardGateFailed,
                allFindings
        );
    }

    public CaseEvalSummary evaluateCase(EvalCase evalCase) {
        List<RunEvalResult> runResults = evalCase.safeOutputs().stream()
                .map(out -> evaluateSingleRun(evalCase, out))
                .toList();

        long passCount = runResults.stream().filter(r -> r.verdict() == Verdict.PASS).count();
        double passRate = runResults.isEmpty() ? 0.0 : (double) passCount / runResults.size();
        double avgScore = runResults.stream().mapToInt(RunEvalResult::qualityScore).average().orElse(0.0);

        Set<Verdict> distinctVerdicts = runResults.stream().map(RunEvalResult::verdict).collect(Collectors.toSet());
        boolean consistentAcrossRuns = distinctVerdicts.size() <= 1;

        Verdict aggregated;
        if (runResults.stream().anyMatch(r -> r.verdict() == Verdict.FAIL)) {
            aggregated = Verdict.FAIL;
        } else if (runResults.stream().anyMatch(r -> r.verdict() == Verdict.BORDERLINE)) {
            aggregated = Verdict.BORDERLINE;
        } else {
            aggregated = Verdict.PASS;
        }

        return new CaseEvalSummary(
                evalCase.caseId(),
                evalCase.title(),
                evalCase.slice(),
                evalCase.expectation().expectedVerdict(),
                evalCase.safeChangeIntent(),
                aggregated,
                passRate,
                avgScore,
                consistentAcrossRuns,
                runResults
        );
    }

    public List<CaseEvalSummary> evaluateAll(List<EvalCase> cases) {
        return cases.stream().map(this::evaluateCase).toList();
    }
}
