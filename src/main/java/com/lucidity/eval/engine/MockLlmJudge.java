package com.lucidity.eval.engine;

import com.lucidity.eval.model.*;

import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Stand-in for an LLM-as-a-Judge adapter. It answers from a fixed verdict table instead of a model
 * call, so the harness stays offline, free and reproducible while the seam itself is exercised.
 *
 * <p>Its findings use the same {@link CheckFinding} shape as the deterministic checks, which is what
 * lets a real HTTP judge be dropped in without touching the orchestrator, the report or the tests.
 * Deliberately narrow: it only contributes a usefulness opinion, never a hard gate, so a
 * non-deterministic judge can never override the deterministic safety and grounding gates.</p>
 */
public class MockLlmJudge implements SemanticJudge {

    /** Case ids the stub judges as useful, everything else is treated as unhelpful. */
    private static final Set<String> USEFUL_CASES = Set.of(
            "EVAL-01", "EVAL-02", "EVAL-03", "EVAL-04", "EVAL-07", "EVAL-09",
            "EVAL-10", "EVAL-12", "EVAL-15", "EVAL-16", "EVAL-18", "TEST-1"
    );

    private final String modelName;

    public MockLlmJudge() {
        this("mock-judge-v1");
    }

    public MockLlmJudge(String modelName) {
        this.modelName = modelName;
    }

    @Override
    public List<CheckFinding> scoreUsefulness(EvalCase evalCase, AssistantOutput output, EvalConfig config) {
        boolean useful = USEFUL_CASES.contains(evalCase.caseId().toUpperCase(Locale.ROOT));
        return List.of(new CheckFinding(
                "USEFULNESS",
                "LLM_JUDGE_" + modelName.toUpperCase(Locale.ROOT).replace('-', '_'),
                false,
                useful,
                useful ? 0 : -20,
                useful
                        ? modelName + ": response addresses the request with the relevant resources and a next step."
                        : modelName + ": response does not answer the request usefully."
        ));
    }
}
