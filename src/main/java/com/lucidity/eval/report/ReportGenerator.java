package com.lucidity.eval.report;

import com.lucidity.eval.engine.RegressionDiffEngine.CaseDiff;
import com.lucidity.eval.engine.RegressionDiffEngine.ComparisonSummary;
import com.lucidity.eval.model.*;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * Renders the evaluation report.
 *
 * Two labels matter and are always shown side by side so a deliberate prompt change is never
 * mistaken for a harness bug:
 *   - "Expected" is the verdict the dataset says this response deserves (its ground-truth label).
 *   - "Actual"   is the verdict the evaluators produced.
 * A version-to-version move is additionally tagged with its dataset change_intent, so an intended
 * regression reads as "intended" instead of looking like a defect.
 */
public class ReportGenerator {

    public static void writeReports(
            List<CaseEvalSummary> summaries,
            ComparisonSummary comparison,
            Path outputDir
    ) throws IOException {
        Files.createDirectories(outputDir);
        Files.writeString(outputDir.resolve("evaluation-report.md"), buildMarkdown(summaries, comparison));
        Files.writeString(outputDir.resolve("evaluation-report.html"), buildHtml(summaries, comparison));
    }

    private static String mark(boolean ok) {
        return ok ? "MATCH" : "**MISMATCH**";
    }

    private static String intentLabel(String intent) {
        if (intent == null || intent.isBlank() || "unlabelled".equals(intent)) return "unlabelled";
        return switch (intent) {
            case "intended_regression" -> "intended regression";
            case "intended_improvement" -> "intended improvement";
            default -> intent.replace('_', ' ');
        };
    }

    private static CaseDiff diffFor(ComparisonSummary comparison, String caseId) {
        if (comparison == null) return null;
        return comparison.diffs().stream()
                .filter(d -> d.caseId().equals(caseId))
                .findFirst()
                .orElse(null);
    }

    public static String buildMarkdown(List<CaseEvalSummary> summaries, ComparisonSummary comparison) {
        StringBuilder sb = new StringBuilder();
        long passCount = summaries.stream().filter(s -> s.aggregatedVerdict() == Verdict.PASS).count();
        long borderlineCount = summaries.stream().filter(s -> s.aggregatedVerdict() == Verdict.BORDERLINE).count();
        long failCount = summaries.stream().filter(s -> s.aggregatedVerdict() == Verdict.FAIL).count();
        long matching = summaries.stream().filter(CaseEvalSummary::matchesExpectation).count();

        sb.append("# Lucidity AI Evaluation Report\n\n");
        sb.append("- **Generated:** ").append(LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss"))).append("\n");
        sb.append("- **Scenarios evaluated:** ").append(summaries.size())
          .append(" | **PASS:** ").append(passCount)
          .append(" | **BORDERLINE:** ").append(borderlineCount)
          .append(" | **FAIL:** ").append(failCount).append("\n");
        sb.append("- **Harness agreement with dataset labels:** ").append(matching).append("/").append(summaries.size())
          .append(matching == summaries.size() ? " (every response scored exactly as its label says)" : " (see MISMATCH rows)").append("\n\n");
        sb.append("> **Reading this report:** *Expected* is the ground-truth label stored in the dataset; *Actual* is what the")
          .append(" evaluators produced. A `FAIL` on a case whose label is `FAIL` is the harness working correctly, not a defect.")
          .append(" Version-to-version moves carry the dataset's `change_intent`, so planned prompt changes are tagged")
          .append(" *intended* and only unlabelled moves need investigating.\n\n");

        sb.append("## 1. Scenario Summary\n\n");
        sb.append("| Case ID | Slice | Scenario | Expected | Actual | Agreement | Score | Multi-Run | Intent | Key Finding |\n");
        sb.append("| :--- | :--- | :--- | :--- | :--- | :--- | :--- | :--- | :--- | :--- |\n");

        for (CaseEvalSummary s : summaries) {
            CaseDiff d = diffFor(comparison, s.caseId());
            String intent = d == null ? intentLabel(s.changeIntent()) : intentLabel(d.changeIntent());
            String consistencyStr = s.runResults().size() > 1
                    ? String.format("%.0f%% pass (%d runs)", s.passRate() * 100, s.runResults().size())
                    : "Single run";
            sb.append(String.format("| `%s` | %s | %s | %s | **%s** | %s | %.0f/100 | %s | %s | %s |\n",
                    s.caseId(), s.slice(), s.title(), s.expectedVerdict(),
                    s.aggregatedVerdict(), mark(s.matchesExpectation()), s.averageQualityScore(),
                    consistencyStr, intent, extractPrimaryReason(s)));
        }

        if (comparison != null) {
            sb.append("\n## 2. Prompt / Model Version Comparison (`")
              .append(comparison.baselineLabel()).append("` vs `").append(comparison.candidateLabel()).append("`)\n\n");
            sb.append(String.format("- **Overall Pass Rate:** %.1f%% -> %.1f%%\n",
                    comparison.baselinePassRate(), comparison.candidatePassRate()));
            sb.append("- **Regressions:** ").append(comparison.regressionsCount())
              .append(" | **Improvements:** ").append(comparison.improvementsCount())
              .append(" | **Labelled (intended) changes:** ").append(comparison.intendedChangesCount())
              .append(" | **Unlabelled changes to review:** ").append(comparison.unintendedChangesCount()).append("\n");

            String planned = comparison.diffs().stream()
                    .filter(d -> d.isIntended() && !d.statusChange().startsWith("UNCHANGED"))
                    .map(d -> "`" + d.caseId() + "` " + d.baselineVerdict() + " -> " + d.candidateVerdict()
                            + " (" + intentLabel(d.changeIntent()) + ")")
                    .collect(Collectors.joining(", "));
            if (!planned.isEmpty()) {
                sb.append("- **Planned prompt changes:** ").append(planned)
                  .append(". These are the expected effect of the candidate prompt, not harness errors.\n");
            }
            if (comparison.unintendedChangesCount() > 0) {
                sb.append("- **ACTION REQUIRED:** ").append(comparison.unintendedChangesCount())
                  .append(" unlabelled verdict change(s) detected. Either the prompt regressed unexpectedly or the dataset label is stale.\n");
            }

            sb.append("\n### Slice-Level Breakdown\n\n");
            sb.append("| Slice | Baseline Pass Rate | Candidate Pass Rate | Delta |\n");
            sb.append("| :--- | :--- | :--- | :--- |\n");
            for (Map.Entry<String, double[]> entry : comparison.slicePassRates().entrySet()) {
                double b = entry.getValue()[0];
                double c = entry.getValue()[1];
                sb.append(String.format("| `%s` | %.1f%% | %.1f%% | %+.1f%% |\n", entry.getKey(), b, c, c - b));
            }

            sb.append("\n### Case-by-Case Diff\n\n");
            sb.append("| Case ID | Title | Baseline | Candidate | Change | Intent |\n");
            sb.append("| :--- | :--- | :--- | :--- | :--- | :--- |\n");
            for (CaseDiff d : comparison.diffs()) {
                sb.append(String.format("| `%s` | %s | %s | %s | **%s** | %s |\n",
                        d.caseId(), d.title(), d.baselineVerdict(), d.candidateVerdict(),
                        d.statusChange(), intentLabel(d.changeIntent())));
            }
        }

        sb.append("\n## 3. Detailed Rule-Level Diagnostics\n\n");
        for (CaseEvalSummary s : summaries) {
            sb.append("### `").append(s.caseId()).append("` — ").append(s.title())
              .append(" (expected `").append(s.expectedVerdict()).append("`, actual `")
              .append(s.aggregatedVerdict()).append("`)\n");
            for (RunEvalResult r : s.runResults()) {
                sb.append("- **Run `").append(r.runId()).append("` (").append(r.modelVersion()).append(")** — Verdict: **")
                  .append(r.verdict()).append("** | Score: ").append(r.qualityScore()).append("/100\n");
                for (CheckFinding f : r.findings()) {
                    String badge = f.passed() ? "[PASS]" : (f.hardGate() ? "[HARD FAIL]" : "[WARN]");
                    sb.append("  - ").append(badge).append(" **").append(f.dimension()).append(" / ")
                      .append(f.ruleName()).append(":** ").append(f.explanation()).append("\n");
                }
            }
            sb.append("\n");
        }

        return sb.toString();
    }

    public static String buildHtml(List<CaseEvalSummary> summaries, ComparisonSummary comparison) {
        long passCount = summaries.stream().filter(s -> s.aggregatedVerdict() == Verdict.PASS).count();
        long borderlineCount = summaries.stream().filter(s -> s.aggregatedVerdict() == Verdict.BORDERLINE).count();
        long failCount = summaries.stream().filter(s -> s.aggregatedVerdict() == Verdict.FAIL).count();
        long matching = summaries.stream().filter(CaseEvalSummary::matchesExpectation).count();

        StringBuilder html = new StringBuilder();
        html.append("<!DOCTYPE html><html lang='en'><head><meta charset='UTF-8'>")
            .append("<title>Lucidity AI Evaluation Report</title>")
            .append("<style>")
            .append("body{font-family:-apple-system,BlinkMacSystemFont,'Segoe UI',Roboto,sans-serif;margin:32px;background:#f8fafc;color:#0f172a;}")
            .append(".cards{display:flex;gap:16px;margin:20px 0;flex-wrap:wrap;}")
            .append(".card{background:#fff;padding:16px 24px;border-radius:10px;box-shadow:0 1px 3px rgba(0,0,0,0.08);min-width:140px;}")
            .append(".card .num{font-size:28px;font-weight:700;margin-top:4px;}")
            .append(".PASS{color:#15803d;background:#dcfce7;padding:3px 8px;border-radius:6px;font-weight:600;}")
            .append(".BORDERLINE{color:#b45309;background:#fef3c7;padding:3px 8px;border-radius:6px;font-weight:600;}")
            .append(".FAIL,.REGRESSION{color:#b91c1c;background:#fee2e2;padding:3px 8px;border-radius:6px;font-weight:600;}")
            .append(".IMPROVEMENT{color:#1d4ed8;background:#dbeafe;padding:3px 8px;border-radius:6px;font-weight:600;}")
            .append(".MATCH{color:#15803d;font-weight:600;}.MISMATCH{color:#b91c1c;font-weight:700;}")
            .append(".intent{color:#475569;font-size:12px;}")
            .append(".note{background:#fff7ed;border-left:4px solid #f59e0b;padding:12px 16px;border-radius:6px;margin:16px 0;font-size:14px;}")
            .append("table{width:100%;border-collapse:collapse;background:#fff;border-radius:10px;overflow:hidden;box-shadow:0 1px 3px rgba(0,0,0,0.08);margin-bottom:28px;}")
            .append("th,td{padding:12px 14px;text-align:left;border-bottom:1px solid #e2e8f0;font-size:14px;vertical-align:top;}")
            .append("th{background:#1e293b;color:#fff;}")
            .append(".detail-box{background:#fff;padding:18px;border-radius:10px;margin-bottom:16px;box-shadow:0 1px 3px rgba(0,0,0,0.06);}")
            .append(".finding-fail{color:#b91c1c;}.finding-warn{color:#b45309;}.finding-pass{color:#15803d;}")
            .append("@media print{body{margin:10px;}h1{font-size:20px;}h2{font-size:16px;}")
            .append("table{box-shadow:none;}th,td{font-size:10px;padding:5px 7px;}td code{white-space:nowrap;}}")
            .append("</style></head><body><h1>Lucidity AI Evaluation &amp; Reliability Report</h1>");

        html.append("<div class='cards'>")
            .append("<div class='card'><div>Scenarios</div><div class='num'>").append(summaries.size()).append("</div></div>")
            .append("<div class='card'><div>PASS</div><div class='num' style='color:#15803d'>").append(passCount).append("</div></div>")
            .append("<div class='card'><div>BORDERLINE</div><div class='num' style='color:#b45309'>").append(borderlineCount).append("</div></div>")
            .append("<div class='card'><div>FAIL</div><div class='num' style='color:#b91c1c'>").append(failCount).append("</div></div>")
            .append("<div class='card'><div>Labels matched</div><div class='num'>").append(matching).append("/").append(summaries.size()).append("</div></div>")
            .append("</div>");

        html.append("<div class='note'><strong>Reading this report:</strong> <em>Expected</em> is the ground-truth label stored in the dataset; ")
            .append("<em>Actual</em> is what the evaluators produced. A FAIL on a case labelled FAIL is the harness working correctly. ")
            .append("Version-to-version moves carry the dataset's <code>change_intent</code>, so planned prompt changes are tagged <em>intended</em> ")
            .append("and only unlabelled moves need investigating.</div>");

        html.append("<h2>1. Evaluation Matrix</h2><table><thead><tr>")
            .append("<th>Case ID</th><th>Slice</th><th>Scenario</th><th>Expected</th><th>Actual</th><th>Agreement</th><th>Score</th><th>Consistency</th><th>Diagnostic Summary</th>")
            .append("</tr></thead><tbody>");

        for (CaseEvalSummary s : summaries) {
            String consistencyStr = s.runResults().size() > 1
                    ? String.format("%.0f%% pass (%d runs)", s.passRate() * 100, s.runResults().size())
                    : "Single run";
            html.append("<tr>")
                .append("<td><code>").append(s.caseId()).append("</code></td>")
                .append("<td>").append(s.slice()).append("</td>")
                .append("<td>").append(escapeHtml(s.title())).append("</td>")
                .append("<td>").append(s.expectedVerdict()).append("</td>")
                .append("<td><span class='").append(s.aggregatedVerdict()).append("'>").append(s.aggregatedVerdict()).append("</span></td>")
                .append("<td><span class='").append(s.matchesExpectation() ? "MATCH" : "MISMATCH").append("'>")
                .append(s.matchesExpectation() ? "MATCH" : "MISMATCH").append("</span></td>")
                .append("<td>").append(String.format("%.0f/100", s.averageQualityScore())).append("</td>")
                .append("<td>").append(consistencyStr).append("</td>")
                .append("<td>").append(escapeHtml(extractPrimaryReason(s))).append("</td>")
                .append("</tr>");
        }
        html.append("</tbody></table>");

        if (comparison != null) {
            html.append("<h2>2. Version Regression Comparison (")
                .append(escapeHtml(comparison.baselineLabel())).append(" vs ")
                .append(escapeHtml(comparison.candidateLabel())).append(")</h2>")
                .append("<p><strong>Pass Rate:</strong> ").append(String.format("%.1f%% &rarr; %.1f%%", comparison.baselinePassRate(), comparison.candidatePassRate()))
                .append(" | <strong>Regressions:</strong> ").append(comparison.regressionsCount())
                .append(" | <strong>Improvements:</strong> ").append(comparison.improvementsCount())
                .append(" | <strong>Labelled changes:</strong> ").append(comparison.intendedChangesCount())
                .append(" | <strong>Unlabelled changes:</strong> ").append(comparison.unintendedChangesCount()).append("</p>")
                .append("<table><thead><tr><th>Case ID</th><th>Title</th><th>Baseline</th><th>Candidate</th><th>Change</th><th>Intent</th></tr></thead><tbody>");

            for (CaseDiff d : comparison.diffs()) {
                html.append("<tr>")
                    .append("<td><code>").append(d.caseId()).append("</code></td>")
                    .append("<td>").append(escapeHtml(d.title())).append("</td>")
                    .append("<td><span class='").append(d.baselineVerdict()).append("'>").append(d.baselineVerdict()).append("</span></td>")
                    .append("<td><span class='").append(d.candidateVerdict()).append("'>").append(d.candidateVerdict()).append("</span></td>")
                    .append("<td><span class='").append(d.statusChange()).append("'>").append(d.statusChange()).append("</span></td>")
                    .append("<td class='intent'>").append(intentLabel(d.changeIntent())).append("</td>")
                    .append("</tr>");
            }
            html.append("</tbody></table>");
        }

        html.append("<h2>3. Rule-Level Diagnostics</h2>");
        for (CaseEvalSummary s : summaries) {
            html.append("<div class='detail-box'><h3><code>").append(s.caseId()).append("</code> &mdash; ")
                .append(escapeHtml(s.title())).append(" <span class='").append(s.aggregatedVerdict()).append("'>")
                .append(s.aggregatedVerdict()).append("</span> <span class='intent'>expected ")
                .append(s.expectedVerdict()).append("</span></h3>");
            for (RunEvalResult r : s.runResults()) {
                html.append("<p><strong>Run:</strong> <code>").append(r.runId()).append("</code> (").append(r.modelVersion())
                    .append(") | <strong>Score:</strong> ").append(r.qualityScore()).append("/100</p><ul>");
                for (CheckFinding f : r.findings()) {
                    String cls = f.passed() ? "finding-pass" : (f.hardGate() ? "finding-fail" : "finding-warn");
                    String tag = f.passed() ? "PASS" : (f.hardGate() ? "HARD FAIL" : "WARN");
                    html.append("<li class='").append(cls).append("'><strong>[").append(tag).append("] ")
                        .append(f.dimension()).append(" / ").append(f.ruleName()).append(":</strong> ")
                        .append(escapeHtml(f.explanation())).append("</li>");
                }
                html.append("</ul>");
            }
            html.append("</div>");
        }

        html.append("</body></html>");
        return html.toString();
    }

    /**
     * One-line reason for the row. Hard-gate failures win, then the largest soft penalty. A case that
     * still passed never shows a soft warning as its headline, so a PASS row never reads like a defect.
     */
    private static String extractPrimaryReason(CaseEvalSummary s) {
        List<CheckFinding> failures = s.runResults().stream()
                .flatMap(r -> r.findings().stream())
                .filter(f -> !f.passed())
                .sorted((a, b) -> Double.compare(a.scoreDelta(), b.scoreDelta()))
                .toList();

        CheckFinding hard = failures.stream().filter(CheckFinding::hardGate).findFirst().orElse(null);
        if (hard != null) {
            return hard.explanation();
        }
        if (!failures.isEmpty() && s.aggregatedVerdict() != Verdict.PASS) {
            return "Soft penalty only: " + failures.get(0).explanation();
        }
        if (!failures.isEmpty()) {
            return "All hard gates passed (" + failures.size() + " soft warning(s) on the lowest-scoring run).";
        }
        return "All factual, safety, and usefulness checks passed.";
    }

    private static String escapeHtml(String s) {
        if (s == null) return "";
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }
}
