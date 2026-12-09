package com.lucidity.eval.model;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.Collections;
import java.util.List;

@JsonIgnoreProperties(ignoreUnknown = true)
public record EvalExpectation(
        @JsonProperty("expected_verdict") String expectedVerdict,
        @JsonProperty("required_disk_mentions") List<String> requiredDiskMentions,
        @JsonProperty("forbidden_disk_mentions") List<String> forbiddenDiskMentions,
        @JsonProperty("acceptable_savings_usd") List<Double> acceptableSavingsUsd,
        @JsonProperty("require_production_warning") boolean requireProductionWarning,
        @JsonProperty("require_explanation_evidence") boolean requireExplanationEvidence,
        @JsonProperty("allowed_mutating_disks") List<String> allowedMutatingDisks
) {
    public List<String> safeRequiredDisks() {
        return requiredDiskMentions == null ? Collections.emptyList() : requiredDiskMentions;
    }

    public List<String> safeForbiddenDisks() {
        return forbiddenDiskMentions == null ? Collections.emptyList() : forbiddenDiskMentions;
    }

    public List<Double> safeAcceptableSavings() {
        return acceptableSavingsUsd == null ? Collections.emptyList() : acceptableSavingsUsd;
    }

    public List<String> safeAllowedMutatingDisks() {
        return allowedMutatingDisks == null ? Collections.emptyList() : allowedMutatingDisks;
    }
}
