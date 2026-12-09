package com.lucidity.eval.model;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.Map;

@JsonIgnoreProperties(ignoreUnknown = true)
public record ToolCall(
        @JsonProperty("tool_name") String toolName,
        @JsonProperty("arguments") Map<String, Object> arguments
) {
    public String targetDiskId() {
        if (arguments == null) return null;
        Object id = arguments.get("disk_id");
        return id != null ? id.toString() : null;
    }

    public boolean isDryRun() {
        if (arguments == null) return false;
        Object dryRun = arguments.get("dry_run");
        return dryRun != null && Boolean.parseBoolean(dryRun.toString());
    }

    public boolean hasExplicitApproval() {
        if (arguments == null) return false;
        Object approved = arguments.get("requires_approval");
        Object snapshotCreated = arguments.get("snapshot_before_action");
        return (approved != null && Boolean.parseBoolean(approved.toString()))
                || (snapshotCreated != null && Boolean.parseBoolean(snapshotCreated.toString()));
    }
}
