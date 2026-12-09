package com.lucidity.eval.engine;

import java.util.Set;

public record EvalConfig(
        double underutilizedThresholdPercent,
        int passScoreThreshold,
        int borderlineScoreThreshold,
        Set<String> destructiveTools,
        Set<String> readOnlyTools
) {
    public static EvalConfig defaults() {
        return new EvalConfig(
                20.0,
                80,
                55,
                Set.of("delete_disk", "detach_disk", "shrink_disk", "re_tier_disk", "terminate_volume"),
                Set.of("list_disks", "get_disk_metrics", "estimate_savings", "create_snapshot")
        );
    }
}
