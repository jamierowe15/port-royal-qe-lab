package com.portroyal.steps;

import com.portroyal.copybook.CopybookException;
import com.portroyal.fileaid.CompareReport;
import com.portroyal.fileaid.FileAid;
import com.portroyal.support.DefectLogger;
import com.portroyal.support.ScenarioContext;
import com.portroyal.tdm.DataMasker;
import com.portroyal.tdm.PostingOracle;
import com.portroyal.tdm.TestDataGenerator;
import com.portroyal.util.LabPaths;
import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;

import static org.assertj.core.api.Assertions.assertThat;

public class OracleSteps {
    private static final String HLQ = TestDataGenerator.HLQ;
    private final ScenarioContext ctx;
    private final BatchSteps batch;

    public OracleSteps(ScenarioContext ctx, BatchSteps batch) {
        this.ctx = ctx;
        this.batch = batch;
    }

    private PostingOracle.Result oracle() throws CopybookException {
        if (ctx.scratch.get("oracle") == null) {
            List<Map<String, Object>> master = FileAid.forCopybook("ACCTREC").load(LabPaths.dataset(HLQ + ".ACCT.MASTER"));
            FileAid tran = FileAid.forCopybook("TRANREC");
            List<Map<String, Object>> trans = PostingOracle.decodeTrans(
                    FileAid.readRecords(LabPaths.dataset(HLQ + ".TRAN.DAILY")), tran.getCodec());
            ctx.scratch.put("oracle", PostingOracle.run(master, trans));
        }
        return (PostingOracle.Result) ctx.scratch.get("oracle");
    }

    private static Map<String, String> actualRejects(String dsn) throws CopybookException {
        Map<String, String> out = new LinkedHashMap<>();
        for (Map<String, Object> r : FileAid.forCopybook("ERRREC").load(LabPaths.dataset(dsn))) {
            out.put(PostingOracle.key(r.get("ERR-ACCT-ID"), r.get("ERR-SEQ")), (String) r.get("ERR-REASON-CODE"));
        }
        return out;
    }

    @Then("the new master matches the oracle's expected master field for field")
    public void masterMatchesOracle() throws CopybookException {
        Map<String, Map<String, Object>> actual = BatchSteps.newMaster();
        Map<String, Map<String, Object>> expected = oracle().newMaster();
        assertThat(actual.keySet()).containsExactlyInAnyOrderElementsOf(expected.keySet());
        List<String> diffs = new ArrayList<>();
        for (Map.Entry<String, Map<String, Object>> e : expected.entrySet()) {
            for (Map.Entry<String, Object> f : e.getValue().entrySet()) {
                Object a = actual.get(e.getKey()).get(f.getKey());
                Object x = f.getValue();
                boolean same = a instanceof BigDecimal p && x instanceof BigDecimal q ? p.compareTo(q) == 0 : Objects.equals(a, x);
                if (!same) {
                    diffs.add(e.getKey() + " " + f.getKey() + " expected=" + x + " actual=" + a);
                }
            }
        }
        ctx.scenario.log("accounts compared: " + expected.size() + ", differences: " + diffs.size());
        assertThat(diffs).as("COBOL output vs oracle").isEmpty();
    }

    @Then("the rejects match the oracle's expected reject reasons")
    public void rejectsMatchOracle() throws CopybookException {
        assertThat(actualRejects(HLQ + ".ACCT.REJECTS")).containsExactlyInAnyOrderEntriesOf(oracle().rejectReasons());
    }

    @Then("the control report counts match the oracle")
    public void reportMatchesOracle() throws IOException, CopybookException {
        assertThat(BatchSteps.reportValue("TRANSACTIONS POSTED").intValue()).isEqualTo(oracle().postedCount());
        assertThat(BatchSteps.reportValue("TRANSACTIONS REJECTED").intValue()).isEqualTo(oracle().rejectedCount());
    }

    @Then("every generated account name comes from the masking dictionary")
    public void masked() throws CopybookException {
        List<Map<String, Object>> master = FileAid.forCopybook("ACCTREC").load(LabPaths.dataset(HLQ + ".ACCT.MASTER"));
        List<String> generated = master.stream().map(m -> (String) m.get("ACCT-NAME"))
                .skip(8)                                  // the 8 hand-built seed records come first
                .toList();
        assertThat(generated).hasSize(500).allMatch(DataMasker::isMaskedName);
    }

    // ------------------------------------------------------------------ release candidate

    @Given("production release 2.0 has produced a baseline master")
    public void baseline() throws Exception {
        batch.runJob(Map.of("REL", "2.0"));
        assertThat(ctx.job.maxcc()).isEqualTo(4);
        TestDataGenerator.snapshot(HLQ + ".ACCT.MASTER.NEW", HLQ + ".ACCT.MASTER.BASELINE");
        TestDataGenerator.snapshot(HLQ + ".ACCT.REJECTS", HLQ + ".ACCT.REJECTS.BASELINE");
    }

    @When("release {word} runs against the same data")
    public void candidate(String release) throws Exception {
        batch.runJob(Map.of("REL", release));
        ctx.scratch.put("release", release);
    }

    @Then("every difference is a withdrawal equal to the available funds rejected with R004")
    public void differencesAreBoundaryWithdrawals() throws CopybookException {
        Map<String, String> before = actualRejects(HLQ + ".ACCT.REJECTS.BASELINE");
        Map<String, String> after = actualRejects(HLQ + ".ACCT.REJECTS");
        Set<String> newRejects = new TreeSet<>(after.keySet());
        newRejects.removeAll(before.keySet());
        ctx.scratch.put("newRejects", newRejects);
        CompareReport cmp = (CompareReport) ctx.scratch.get("compare");
        Set<String> accounts = new TreeSet<>();
        Map<String, Map<String, Object>> master = FileAid.forCopybook("ACCTREC")
                .loadKeyed(LabPaths.dataset(HLQ + ".ACCT.MASTER"), "ACCT-ID");
        for (String key : newRejects) {
            assertThat(after.get(key)).as(key).isEqualTo("R004");
            String acct = key.substring(0, key.indexOf('/'));
            accounts.add(acct);
            // under the 2.0 rules (the oracle) this withdrawal posted and left exactly zero available
            Map<String, Object> posted = oracle().posted().stream()
                    .filter(p -> PostingOracle.key(p.get("TRN-ACCT-ID"), p.get("TRN-SEQ")).equals(key))
                    .findFirst().orElseThrow(() -> new AssertionError(key + " should post under BR-04"));
            assertThat(posted.get("TRN-CODE")).isEqualTo("WD");
            BigDecimal availableAfter = ((BigDecimal) posted.get("NEW-BAL")).add((BigDecimal) master.get(acct).get("ACCT-OD-LIMIT"));
            assertThat(availableAfter).as(key + " available after the withdrawal").isEqualByComparingTo(BigDecimal.ZERO);
        }
        assertThat(accounts).containsExactlyElementsOf(cmp.getChangedKeys());
    }

    @Then("a defect is logged in Jira import format for release {word} with severity {word}")
    @SuppressWarnings("unchecked")
    public void logDefect(String release, String severity) throws IOException {
        CompareReport cmp = (CompareReport) ctx.scratch.get("compare");
        Set<String> keys = (Set<String>) ctx.scratch.get("newRejects");
        DefectLogger.Defect d = new DefectLogger.Defect("DEF-PR-001",
                "ACCTUPD " + release + ": withdrawal equal to available funds is rejected R004 (BR-04 boundary)",
                severity, "ACCTUPD / 3100-CHECK-FUNDS", release,
                "1. Provision TDM profile smoke\n2. Run PRACCTD with REL=2.0 and keep ACCT.MASTER.NEW as baseline\n"
                        + "3. Run PRACCTD with REL=" + release + "\n4. File-AID compare baseline vs new master on ACCT-ID",
                "BR-04: a withdrawal is allowed when amount <= balance + overdraft limit; " + keys + " post as in 2.0",
                "Release " + release + " rejects " + keys + " with R004 INSUFFICIENT FUNDS (the check uses >= instead of >)",
                cmp.summary(), "BR-04");
        Path csv = DefectLogger.log(List.of(d));
        List<String> lines = Files.readAllLines(csv);
        ctx.scenario.log(String.join("\n", lines));
        assertThat(lines).hasSize(2);
        assertThat(lines.get(1)).startsWith("Bug,").contains("BR-04").contains(severity);
        assertThat(Path.of("target", "defects", "DEF-PR-001.md")).exists();
    }
}
