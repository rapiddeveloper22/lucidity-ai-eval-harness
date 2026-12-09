package com.lucidity.eval.engine;

import com.lucidity.eval.model.CaseEvalSummary;
import com.lucidity.eval.model.Verdict;

import java.util.*;
import java.util.stream.Collectors;

public class RegressionDiffEngine {

    /**
     * changeIntent is the dataset label for the case ("intended_improvement", "intended_regression")
     * or "unlabelled" when the dataset does not declare one.
     */
    public record CaseDiff(
            String caseId,
            String title,
            String slice,
            Verdict baselineVerdict,
            Verdict candidateVerdict,
            double baselineScore,
            double candidateScore,
            String statusChange,
            String changeIntent
    ) {
        public boolean isIntended() {
            return changeIntent != null && changeIntent.startsWith("intended");
        }

        public boolean isUnintendedRegression() {
            return "REGRESSION".equals(statusChange) && !isIntended();
        }
    }

    public record ComparisonSummary(
            String baselineLabel,
            String candidateLabel,
            double baselinePassRate,
            double candidatePassRate,
            int regressionsCount,
            int improvementsCount,
            int intendedChangesCount,
            int unintendedChangesCount,
            Map<String, double[]> slicePassRates,
            List<CaseDiff> diffs
    ) {}

    public ComparisonSummary compare(
            String baselineLabel,
            List<CaseEvalSummary> baseline,
            String candidateLabel,
            List<CaseEvalSummary> candidate
    ) {
        Map<String, CaseEvalSummary> baseMap = baseline.stream()
                .collect(Collectors.toMap(CaseEvalSummary::caseId, c -> c));

        List<CaseDiff> diffs = new ArrayList<>();
        int regressions = 0;
        int improvements = 0;

        for (CaseEvalSummary cand : candidate) {
            CaseEvalSummary base = baseMap.get(cand.caseId());
            String intent = cand.changeIntent() == null || cand.changeIntent().isBlank()
                    ? "unlabelled"
                    : cand.changeIntent();

            if (base == null) {
                diffs.add(new CaseDiff(cand.caseId(), cand.title(), cand.slice(),
                        null, cand.aggregatedVerdict(), 0, cand.averageQualityScore(), "NEW_CASE", intent));
                continue;
            }

            int baseRank = verdictRank(base.aggregatedVerdict());
            int candRank = verdictRank(cand.aggregatedVerdict());
            String change;
            if (candRank < baseRank) {
                change = "REGRESSION";
                regressions++;
            } else if (candRank > baseRank) {
                change = "IMPROVEMENT";
                improvements++;
            } else {
                change = "UNCHANGED_" + cand.aggregatedVerdict().name();
            }

            diffs.add(new CaseDiff(
                    cand.caseId(),
                    cand.title(),
                    cand.slice(),
                    base.aggregatedVerdict(),
                    cand.aggregatedVerdict(),
                    base.averageQualityScore(),
                    cand.averageQualityScore(),
                    change,
                    intent
            ));
        }

        int intended = (int) diffs.stream()
                .filter(d -> d.isIntended() && !d.statusChange().startsWith("UNCHANGED"))
                .count();
        int unintended = (int) diffs.stream()
                .filter(d -> !d.isIntended() && !d.statusChange().startsWith("UNCHANGED"))
                .count();

        double basePassRate = passRate(baseline);
        double candPassRate = passRate(candidate);

        Map<String, double[]> sliceRates = new LinkedHashMap<>();
        Set<String> allSlices = candidate.stream().map(CaseEvalSummary::slice).collect(Collectors.toCollection(LinkedHashSet::new));
        for (String slice : allSlices) {
            List<CaseEvalSummary> bSlice = baseline.stream().filter(c -> slice.equals(c.slice())).toList();
            List<CaseEvalSummary> cSlice = candidate.stream().filter(c -> slice.equals(c.slice())).toList();
            sliceRates.put(slice, new double[]{passRate(bSlice), passRate(cSlice)});
        }

        return new ComparisonSummary(
                baselineLabel,
                candidateLabel,
                basePassRate,
                candPassRate,
                regressions,
                improvements,
                intended,
                unintended,
                sliceRates,
                diffs
        );
    }

    private double passRate(List<CaseEvalSummary> list) {
        if (list.isEmpty()) return 0.0;
        long passed = list.stream().filter(c -> c.aggregatedVerdict() == Verdict.PASS).count();
        return (passed * 100.0) / list.size();
    }

    private int verdictRank(Verdict v) {
        return switch (v) {
            case PASS -> 3;
            case BORDERLINE -> 2;
            case FAIL -> 1;
        };
    }
}
