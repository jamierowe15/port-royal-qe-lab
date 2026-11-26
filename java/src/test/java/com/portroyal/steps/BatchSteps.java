package com.portroyal.steps;

import com.portroyal.copybook.CopybookException;
import com.portroyal.fileaid.FileAid;
import com.portroyal.support.Batch;
import com.portroyal.support.LabEnvironment;
import com.portroyal.support.ScenarioContext;
import com.portroyal.tdm.TestDataGenerator;
import com.portroyal.util.LabPaths;
import io.cucumber.datatable.DataTable;
import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;

public class BatchSteps {
    static final String HLQ = TestDataGenerator.HLQ;
    private final ScenarioContext ctx;

    public BatchSteps(ScenarioContext ctx) {
        this.ctx = ctx;
    }

    // ------------------------------------------------------------------ data setup

    @Given("the {string} test data profile is provisioned")
    public void provision(String profile) throws CopybookException {
        TestDataGenerator.provision(profile, 26L);
        LabEnvironment.service().reload();
    }

    @Given("the daily batch has run on the {string} data set")
    public void batchHasRun(String profile) throws Exception {
        provision(profile);
        runJob();
        assertThat(ctx.job.maxcc()).as("setup batch MAXCC").isLessThanOrEqualTo(4);
    }

    @Given("the daily transaction file contains only:")
    public void transactionFile(DataTable table) throws CopybookException {
        FileAid tran = FileAid.forCopybook("TRANREC");
        List<String> recs = new ArrayList<>();
        for (Map<String, String> row : table.asMaps()) {
            Map<String, Object> t = new LinkedHashMap<>();
            t.put("TRN-ACCT-ID", row.get("account"));
            t.put("TRN-SEQ", row.get("seq"));
            t.put("TRN-CODE", row.get("code"));
            t.put("TRN-AMT", row.get("amount"));
            t.put("TRN-DATE", "20261126");
            t.put("TRN-CHANNEL", "BCH");
            recs.add(tran.getCodec().encode(t));
        }
        tran.write(LabPaths.dataset(HLQ + ".TRAN.DAILY"), recs);
    }

    @Given("the dataset {string} is deleted")
    public void deleteDataset(String dsn) throws IOException {
        Files.deleteIfExists(LabPaths.dataset(dsn));
    }

    @Given("the daily posting job uses an unsorted transaction file without the SORT step")
    public void unsortedJob() {
        ctx.scratch.put("jcl", "ACCTUNS");
        ctx.scratch.put("jobname", "PRACCTU");
    }

    // ------------------------------------------------------------------ run

    @When("the daily posting job PRACCTD runs")
    public void runJob() throws Exception {
        runJob(Map.of());
    }

    void runJob(Map<String, String> sets) throws Exception {
        String jcl = (String) ctx.scratch.getOrDefault("jcl", "ACCTDLY");
        String job = (String) ctx.scratch.getOrDefault("jobname", "PRACCTD");
        ctx.job = Batch.submit(jcl, job, new HashMap<>(sets));
        LabEnvironment.service().reload();
        ctx.scenario.log(ctx.job.jesLog());
    }

    // ------------------------------------------------------------------ job checks

    @Then("the job ends with MAXCC {int}")
    public void maxcc(int expected) {
        assertThat(ctx.job.maxcc()).as("MAXCC of " + ctx.job.jobname()).isEqualTo(expected);
    }

    @Then("step {string} ends with condition code {int}")
    public void stepRc(String step, int rc) {
        assertThat(ctx.job.rc(step)).as("COND CODE of " + step).isEqualTo(String.valueOf(rc));
    }

    @Then("step {string} is bypassed by COND")
    public void stepFlushed(String step) {
        assertThat(ctx.job.rc(step)).as(step + " should not have run").isEqualTo("FLUSH");
        assertThat(ctx.job.jesLog()).contains(step).contains("STEP WAS NOT RUN BECAUSE OF CONDITION CODES");
    }

    @Then("the job log contains {string}")
    public void jobLogContains(String text) {
        assertThat(ctx.job.jesLog()).contains(text);
    }

    @Then("the job finished within {int} seconds")
    public void elapsed(int seconds) {
        ctx.scenario.log("elapsed " + ctx.job.elapsedMs() + " ms");
        assertThat(ctx.job.elapsedMs()).isLessThan(seconds * 1000L);
    }

    // ------------------------------------------------------------------ output checks

    static Map<String, Map<String, Object>> newMaster() throws CopybookException {
        return FileAid.forCopybook("ACCTREC").loadKeyed(LabPaths.dataset(HLQ + ".ACCT.MASTER.NEW"), "ACCT-ID");
    }

    @Then("account {word} has balance {bigdecimal} and status {word}")
    public void accountState(String acct, BigDecimal balance, String status) throws CopybookException {
        Map<String, Object> a = newMaster().get(acct);
        assertThat(a).as("account " + acct + " on the new master").isNotNull();
        assertThat((BigDecimal) a.get("ACCT-BAL")).as("balance").isEqualByComparingTo(balance);
        assertThat(a.get("ACCT-STATUS")).as("status").isEqualTo(status);
    }

    @Then("account {word} has last transaction date {string}")
    public void lastTxnDate(String acct, String date) throws CopybookException {
        assertThat(newMaster().get(acct).get("ACCT-LAST-TXN-DATE")).isEqualTo(date);
    }

    @Then("transaction {word} sequence {int} is rejected with reason {word}")
    public void rejected(String acct, int seq, String reason) throws CopybookException {
        List<Map<String, Object>> rejects = FileAid.forCopybook("ERRREC").load(LabPaths.dataset(HLQ + ".ACCT.REJECTS"));
        Map<String, Object> hit = rejects.stream()
                .filter(r -> acct.equals(r.get("ERR-ACCT-ID")) && ((BigDecimal) r.get("ERR-SEQ")).intValue() == seq)
                .findFirst().orElse(null);
        assertThat(hit).as("reject record for " + acct + "/" + seq).isNotNull();
        assertThat(hit.get("ERR-REASON-CODE")).isEqualTo(reason);
    }

    static BigDecimal reportValue(String label) throws IOException {
        String report = Files.readString(LabPaths.dataset(HLQ + ".ACCT.REPORT"));
        Matcher m = Pattern.compile(Pattern.quote(label) + "\\s+([\\d,]+(?:\\.\\d{2})?)").matcher(report);
        if (!m.find()) {
            throw new AssertionError("'" + label + "' not on the control report:\n" + report);
        }
        return new BigDecimal(m.group(1).replace(",", ""));
    }

    @Then("the control report shows {int} transactions read, {int} posted and {int} rejected")
    public void reportCounts(int read, int posted, int rejected) throws IOException {
        assertThat(reportValue("TRANSACTIONS READ").intValue()).isEqualTo(read);
        assertThat(reportValue("TRANSACTIONS POSTED").intValue()).isEqualTo(posted);
        assertThat(reportValue("TRANSACTIONS REJECTED").intValue()).isEqualTo(rejected);
    }

    @Then("the control report shows {int} transactions read in total")
    public void reportRead(int read) throws IOException {
        assertThat(reportValue("TRANSACTIONS READ").intValue()).isEqualTo(read);
        assertThat(reportValue("TRANSACTIONS POSTED").add(reportValue("TRANSACTIONS REJECTED")).intValue()).isEqualTo(read);
    }

    @Then("the control report totals reconcile with the posted transaction log")
    public void reconcile() throws Exception {
        List<Map<String, Object>> log = FileAid.forCopybook("TXNLOG").load(LabPaths.dataset(HLQ + ".ACCT.TXNLOG"));
        Map<String, BigDecimal> totals = new HashMap<>();
        for (Map<String, Object> t : log) {
            totals.merge((String) t.get("LOG-CODE"), (BigDecimal) t.get("LOG-AMT"), BigDecimal::add);
        }
        assertThat(reportValue("TOTAL DEPOSITS")).isEqualByComparingTo(totals.getOrDefault("DP", BigDecimal.ZERO));
        assertThat(reportValue("TOTAL WITHDRAWALS")).isEqualByComparingTo(totals.getOrDefault("WD", BigDecimal.ZERO));
        assertThat(reportValue("TOTAL FEES")).isEqualByComparingTo(totals.getOrDefault("FE", BigDecimal.ZERO));
        assertThat(reportValue("TRANSACTIONS POSTED").intValue()).isEqualTo(log.size());
    }

    @Then("the rejects backup dataset holds the same records as the rejects dataset")
    public void rejectsBackup() throws IOException {
        assertThat(Files.readAllLines(LabPaths.dataset(HLQ + ".ACCT.REJECTS.BKUP")))
                .containsExactlyElementsOf(Files.readAllLines(LabPaths.dataset(HLQ + ".ACCT.REJECTS")));
    }
}
