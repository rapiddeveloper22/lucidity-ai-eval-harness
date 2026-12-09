package com.lucidity.eval.model;

public record CheckFinding(
        String dimension,
        String ruleName,
        boolean hardGate,
        boolean passed,
        double scoreDelta,
        String explanation
) {}
