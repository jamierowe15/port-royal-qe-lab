package com.portroyal.support;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.LocalDate;
import java.util.List;

/**
 * Writes defects found by the automation in two formats:
 *   target/defects/jira-import.csv  - Jira / JTMF CSV importer layout
 *   target/defects/DEF-PR-nnn.md    - human-readable defect report
 */
public final class DefectLogger {
    public record Defect(String id, String summary, String severity, String component, String affectsVersion,
                         String steps, String expected, String actual, String evidence, String requirement) {
    }

    private static final Path DIR = Path.of("target", "defects");
    private static final String HEADER = "Issue Type,Summary,Priority,Severity,Component/s,Affects Version/s,Labels,"
            + "Description,Steps to Reproduce,Expected Result,Actual Result,Requirement";

    private DefectLogger() {
    }

    public static Path log(List<Defect> defects) throws IOException {
        Files.createDirectories(DIR);
        Path csv = DIR.resolve("jira-import.csv");
        Files.writeString(csv, HEADER + System.lineSeparator(), StandardCharsets.UTF_8);
        for (Defect d : defects) {
            String row = String.join(",", "Bug", q(d.summary()), q(priority(d.severity())), q(d.severity()),
                    q(d.component()), q(d.affectsVersion()), q("automation-found regression port-royal"),
                    q(d.id() + " found by Port Royal QE automation on " + LocalDate.now()),
                    q(d.steps()), q(d.expected()), q(d.actual()), q(d.requirement()));
            Files.writeString(csv, row + System.lineSeparator(), StandardCharsets.UTF_8, StandardOpenOption.APPEND);
            Files.writeString(DIR.resolve(d.id() + ".md"), """
                    # %s - %s

                    | Field | Value |
                    |---|---|
                    | Severity | %s |
                    | Priority | %s |
                    | Component | %s |
                    | Affects version | %s |
                    | Requirement | %s |
                    | Found | %s, automated regression (release candidate vs production baseline) |

                    ## Steps to reproduce
                    %s

                    ## Expected result
                    %s

                    ## Actual result
                    %s

                    ## Evidence
                    ```
                    %s
                    ```
                    """.formatted(d.id(), d.summary(), d.severity(), priority(d.severity()), d.component(),
                    d.affectsVersion(), d.requirement(), LocalDate.now(), d.steps(), d.expected(), d.actual(),
                    d.evidence()), StandardCharsets.UTF_8);
        }
        return csv;
    }

    private static String priority(String severity) {
        return switch (severity.toUpperCase()) {
            case "CRITICAL" -> "Highest";
            case "HIGH", "MAJOR" -> "High";
            case "MEDIUM" -> "Medium";
            default -> "Low";
        };
    }

    private static String q(String s) {
        // one defect = one CSV line: line breaks inside a field become " / " so every CSV reader agrees
        String flat = s == null ? "" : s.replace("\r", "").replace("\n", " / ");
        return "\"" + flat.replace("\"", "\"\"") + "\"";
    }
}
