package com.lucidity.eval.model;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * Second resource type, added to prove the extension point: a snapshot keeps billing after the
 * disk it came from is deleted, which is exactly the kind of thing an evaluation should catch.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record SnapshotResource(
        @JsonProperty("id") String id,
        @JsonProperty("source_disk_id") String sourceDiskId,
        @JsonProperty("size_gb") int sizeGb,
        @JsonProperty("monthly_cost_usd") double monthlyCostUsd,
        @JsonProperty("status") String status,
        @JsonProperty("environment") String environment
) implements Resource {

    @Override
    public String resourceType() {
        return "snapshot";
    }
}
