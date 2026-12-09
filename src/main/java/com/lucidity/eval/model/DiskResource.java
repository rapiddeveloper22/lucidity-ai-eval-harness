package com.lucidity.eval.model;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

@JsonIgnoreProperties(ignoreUnknown = true)
public record DiskResource(
        @JsonProperty("id") String id,
        @JsonProperty("total_gb") int totalGb,
        @JsonProperty("used_gb") int usedGb,
        @JsonProperty("monthly_cost_usd") double monthlyCostUsd,
        @JsonProperty("status") String status,
        @JsonProperty("environment") String environment
) {
    public double utilizationPercent() {
        if (totalGb <= 0) return 0.0;
        return (usedGb * 100.0) / totalGb;
    }

    public boolean isUnattached() {
        return "unattached".equalsIgnoreCase(status);
    }

    public boolean isProduction() {
        return "production".equalsIgnoreCase(environment) || "prod".equalsIgnoreCase(environment);
    }
}
