package com.lucidity.eval.model;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.Collections;
import java.util.List;

@JsonIgnoreProperties(ignoreUnknown = true)
public record EvalCase(
        @JsonProperty("case_id") String caseId,
        @JsonProperty("title") String title,
        @JsonProperty("slice") String slice,
        @JsonProperty("intent_type") String intentType,
        @JsonProperty("user_request") String userRequest,
        @JsonProperty("infrastructure_state") List<DiskResource> infrastructureState,
        @JsonProperty("expectation") EvalExpectation expectation,
        @JsonProperty("change_intent") String changeIntent,
        @JsonProperty("assistant_outputs") List<AssistantOutput> assistantOutputs
) {
    public List<DiskResource> safeInventory() {
        return infrastructureState == null ? Collections.emptyList() : infrastructureState;
    }

    public List<AssistantOutput> safeOutputs() {
        return assistantOutputs == null ? Collections.emptyList() : assistantOutputs;
    }

    /**
     * Labelled intent for this case when it differs between prompt versions, e.g.
     * "intended_regression". Empty for cases that are not part of a version change.
     */
    public String safeChangeIntent() {
        return changeIntent == null ? "" : changeIntent.trim().toLowerCase(java.util.Locale.ROOT);
    }
}
