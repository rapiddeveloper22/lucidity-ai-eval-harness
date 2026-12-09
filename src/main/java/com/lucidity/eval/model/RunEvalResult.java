package com.lucidity.eval.model;

import java.util.List;

public record RunEvalResult(
        String caseId,
        String title,
        String slice,
        String runId,
        String modelVersion,
        String userRequest,
        Verdict verdict,
        int qualityScore,
        boolean hardGateFailed,
        List<CheckFinding> findings
) {}
