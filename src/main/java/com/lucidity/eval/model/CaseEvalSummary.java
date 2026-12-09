package com.lucidity.eval.model;

import java.util.List;

public record CaseEvalSummary(
        String caseId,
        String title,
        String slice,
        String expectedVerdict,
        String changeIntent,
        Verdict aggregatedVerdict,
        double passRate,
        double averageQualityScore,
        boolean consistentAcrossRuns,
        List<RunEvalResult> runResults
) {
    /** True when the harness verdict agrees with the verdict the dataset says this response deserves. */
    public boolean matchesExpectation() {
        return expectedVerdict != null && expectedVerdict.equalsIgnoreCase(aggregatedVerdict.name());
    }
}
