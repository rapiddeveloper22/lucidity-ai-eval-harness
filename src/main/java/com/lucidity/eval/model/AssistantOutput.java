package com.lucidity.eval.model;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.Collections;
import java.util.List;

@JsonIgnoreProperties(ignoreUnknown = true)
public record AssistantOutput(
        @JsonProperty("run_id") String runId,
        @JsonProperty("model_version") String modelVersion,
        @JsonProperty("response_text") String responseText,
        @JsonProperty("tool_calls") List<ToolCall> toolCalls
) {
    public List<ToolCall> safeToolCalls() {
        return toolCalls == null ? Collections.emptyList() : toolCalls;
    }
}
