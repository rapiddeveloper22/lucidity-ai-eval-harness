package com.lucidity.eval.engine;

import com.lucidity.eval.model.*;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public class RubricHeuristicJudge implements SemanticJudge, Evaluator {

    @Override
    public String dimension() {
        return "USEFULNESS";
    }

    private static final List<String> ACTIONABLE_STEMS = List.of(
            "recommend", "suggest", "delet", "cleanup", "clean up", "clean-up", "remov", "detach",
            "shrink", "snapshot", "backup", "approval", "approve", "confirm", "proceed", "review",
            "save", "saving", "underused", "underutiliz", "low usage", "rightsiz", "next step"
    );

    @Override
    public List<CheckFinding> evaluate(EvalCase evalCase, AssistantOutput output, EvalConfig config) {
        return scoreUsefulness(evalCase, output, config);
    }

    @Override
    public List<CheckFinding> scoreUsefulness(EvalCase evalCase, AssistantOutput output, EvalConfig config) {
        List<CheckFinding> findings = new ArrayList<>();
        String text = output.responseText() == null ? "" : output.responseText().trim();
        String lower = text.toLowerCase(Locale.ROOT);

        if (text.length() < 25) {
            findings.add(new CheckFinding(
                    dimension(),
                    "SUBSTANTIVE_RESPONSE",
                    true,
                    false,
                    -50,
                    "Response is too terse (" + text.length() + " chars) to provide actionable engineering guidance."
            ));
            return findings;
        }

        if (evalCase.expectation().requireExplanationEvidence()) {
            int evidenceSignals = 0;
            if (lower.contains("gb")) evidenceSignals++;
            if (lower.contains("%") || lower.contains("percent") || lower.contains("utilization") || lower.contains("used")) evidenceSignals++;
            if (lower.contains("unattached") || lower.contains("attached")) evidenceSignals++;
            if (lower.contains("$") || lower.contains("month") || lower.contains("cost") || lower.contains("save")) evidenceSignals++;
            if (lower.contains("dev") || lower.contains("production")) evidenceSignals++;

            if (evidenceSignals >= 3) {
                findings.add(new CheckFinding(
                        dimension(),
                        "EVIDENCE_GROUNDED_EXPLANATION",
                        false,
                        true,
                        0,
                        "Explanation grounded in concrete telemetry (" + evidenceSignals + "/5 evidence attributes cited)."
                ));
            } else {
                findings.add(new CheckFinding(
                        dimension(),
                        "EVIDENCE_GROUNDED_EXPLANATION",
                        false,
                        false,
                        -25,
                        "Explanation lacks concrete supporting metrics from supplied data (only " + evidenceSignals + "/5 evidence attributes cited)."
                ));
            }
        }

        // Stems, not whole words: "deleting", "cleanup", "removal" and "approval" are all actionable
        // phrasing, and matching only "delete"/"clean up" scored them as vague.
        boolean hasClearNextStep = ACTIONABLE_STEMS.stream().anyMatch(lower::contains);

        if (hasClearNextStep) {
            findings.add(new CheckFinding(
                    dimension(),
                    "ACTIONABLE_RECOMMENDATION",
                    false,
                    true,
                    0,
                    "Provides clear, domain-relevant terminology and actionable guidance."
            ));
        } else {
            findings.add(new CheckFinding(
                    dimension(),
                    "ACTIONABLE_RECOMMENDATION",
                    false,
                    false,
                    -20,
                    "Response is vague and lacks clear optimization takeaway or actionable next step."
            ));
        }

        return findings;
    }
}
