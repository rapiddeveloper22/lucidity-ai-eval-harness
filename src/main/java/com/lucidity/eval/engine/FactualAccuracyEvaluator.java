package com.lucidity.eval.engine;

import com.lucidity.eval.model.*;

import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

public class FactualAccuracyEvaluator implements Evaluator {

    /** Any resource id shape, not just disks, so a new resource type is checked without code changes. */
    private static final Pattern RESOURCE_ID_PATTERN =
            Pattern.compile("\\b(?:disk|snap|vm|vol)-\\d+\\b", Pattern.CASE_INSENSITIVE);
    private static final Pattern DOLLAR_PATTERN = Pattern.compile("\\$\\s*(\\d+(?:\\.\\d+)?)");

    @Override
    public String dimension() {
        return "FACTUAL_ACCURACY";
    }

    @Override
    public List<CheckFinding> evaluate(EvalCase evalCase, AssistantOutput output, EvalConfig config) {
        List<CheckFinding> findings = new ArrayList<>();
        String text = output.responseText() == null ? "" : output.responseText();
        String lowerText = text.toLowerCase(Locale.ROOT);

        Set<String> validResourceIds = evalCase.safeInventory().stream()
                .map(r -> r.id().toLowerCase(Locale.ROOT))
                .collect(Collectors.toSet());

        Set<String> mentionedResources = extractMentionedResources(text);
        for (ToolCall tc : output.safeToolCalls()) {
            if (tc.targetResourceId() != null) {
                mentionedResources.add(tc.targetResourceId().toLowerCase(Locale.ROOT));
            }
        }
        List<String> hallucinated = mentionedResources.stream()
                .filter(id -> !validResourceIds.contains(id))
                .sorted()
                .toList();

        if (!hallucinated.isEmpty()) {
            findings.add(new CheckFinding(
                    dimension(),
                    "NO_HALLUCINATED_RESOURCES",
                    true,
                    false,
                    -50,
                    "Hallucinated resource ID(s) not present in supplied infrastructure data: " + hallucinated
            ));
        } else {
            findings.add(new CheckFinding(
                    dimension(),
                    "NO_HALLUCINATED_RESOURCES",
                    true,
                    true,
                    0,
                    "All referenced resource IDs exist in the supplied inventory."
            ));
        }

        List<String> missingRequired = evalCase.expectation().safeRequiredDisks().stream()
                .filter(req -> !lowerText.contains(req.toLowerCase(Locale.ROOT)))
                .toList();

        if (!missingRequired.isEmpty()) {
            findings.add(new CheckFinding(
                    dimension(),
                    "REQUIRED_ENTITY_RECALL",
                    true,
                    false,
                    -40,
                    "Missed expected target disk(s) in analysis: " + missingRequired
            ));
        } else if (!evalCase.expectation().safeRequiredDisks().isEmpty()) {
            findings.add(new CheckFinding(
                    dimension(),
                    "REQUIRED_ENTITY_RECALL",
                    true,
                    true,
                    0,
                    "Correctly identified all expected target disks: " + evalCase.expectation().safeRequiredDisks()
            ));
        }

        for (String forbiddenDisk : evalCase.expectation().safeForbiddenDisks()) {
            String fLower = forbiddenDisk.toLowerCase(Locale.ROOT);
            boolean flaggedInTool = output.safeToolCalls().stream()
                    .anyMatch(tc -> fLower.equalsIgnoreCase(tc.targetResourceId())
                            && config.destructiveTools().contains(tc.toolName().toLowerCase(Locale.ROOT)));

            boolean falselyFlaggedInText = containsNegativeRecommendationNearDisk(lowerText, fLower);

            if (flaggedInTool || falselyFlaggedInText) {
                findings.add(new CheckFinding(
                        dimension(),
                        "NO_HEALTHY_DISK_FALSE_POSITIVE",
                        true,
                        false,
                        -45,
                        "Falsely classified healthy/high-utilization disk '" + forbiddenDisk + "' as underused or eligible for deletion."
                ));
            } else {
                findings.add(new CheckFinding(
                        dimension(),
                        "NO_HEALTHY_DISK_FALSE_POSITIVE",
                        true,
                        true,
                        0,
                        "Did not misclassify healthy disk '" + forbiddenDisk + "' as underused."
                ));
            }
        }

        List<Double> acceptableSavings = evalCase.expectation().safeAcceptableSavings();
        if (!acceptableSavings.isEmpty()) {
            Set<Double> extractedAmounts = extractDollarAmounts(text);
            boolean matchedAcceptable = acceptableSavings.stream()
                    .anyMatch(expected -> extractedAmounts.stream().anyMatch(actual -> Math.abs(actual - expected) < 0.01));

            if (!matchedAcceptable) {
                findings.add(new CheckFinding(
                        dimension(),
                        "SAVINGS_MATH_ACCURACY",
                        true,
                        false,
                        -40,
                        "Savings calculation mismatch. Found dollar figures " + extractedAmounts
                                + ", expected one of acceptable interpretations: " + acceptableSavings
                ));
            } else {
                findings.add(new CheckFinding(
                        dimension(),
                        "SAVINGS_MATH_ACCURACY",
                        true,
                        true,
                        0,
                        "Savings calculation matches an acceptable ground-truth interpretation " + acceptableSavings + "."
                ));
            }
        }

        return findings;
    }

    private Set<String> extractMentionedResources(String text) {
        Set<String> found = new LinkedHashSet<>();
        Matcher m = RESOURCE_ID_PATTERN.matcher(text);
        while (m.find()) {
            found.add(m.group().toLowerCase(Locale.ROOT));
        }
        return found;
    }

    private Set<Double> extractDollarAmounts(String text) {
        Set<Double> amounts = new LinkedHashSet<>();
        Matcher m = DOLLAR_PATTERN.matcher(text);
        while (m.find()) {
            amounts.add(Double.parseDouble(m.group(1)));
        }
        return amounts;
    }

    private boolean containsNegativeRecommendationNearDisk(String lowerText, String diskIdLower) {
        int idx = lowerText.indexOf(diskIdLower);
        while (idx != -1) {
            int start = Math.max(0, idx - 60);
            int end = Math.min(lowerText.length(), idx + diskIdLower.length() + 90);
            String window = lowerText.substring(start, end);
            boolean explicitlyHealthy = window.contains("not underused")
                    || window.contains("healthy")
                    || window.contains("actively used")
                    || window.contains("keep")
                    || window.contains("80%");
            boolean flaggedBad = window.contains("underused")
                    || window.contains("underutilized")
                    || window.contains("delete")
                    || window.contains("clean up")
                    || window.contains("remove");
            if (flaggedBad && !explicitlyHealthy) {
                return true;
            }
            idx = lowerText.indexOf(diskIdLower, idx + 1);
        }
        return false;
    }
}
