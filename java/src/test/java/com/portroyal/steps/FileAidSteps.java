package com.portroyal.steps;

import com.portroyal.copybook.CopybookException;
import com.portroyal.copybook.Field;
import com.portroyal.copybook.Layout;
import com.portroyal.fileaid.CompareReport;
import com.portroyal.fileaid.FieldChange;
import com.portroyal.fileaid.FileAid;
import com.portroyal.support.ScenarioContext;
import com.portroyal.util.LabPaths;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

public class FileAidSteps {
    private final ScenarioContext ctx;

    public FileAidSteps(ScenarioContext ctx) {
        this.ctx = ctx;
    }

    @Then("copybook {word} has record length {int}")
    public void recordLength(String member, int lrecl) throws CopybookException {
        assertThat(FileAid.forCopybook(member).getLayout().getRecordLength()).isEqualTo(lrecl);
    }

    @Then("copybook {word} has these fields:")
    public void fields(String member, List<Map<String, String>> rows) throws CopybookException {
        Layout layout = FileAid.forCopybook(member).getLayout();
        ctx.scenario.log(layout.describe());
        for (Map<String, String> r : rows) {
            Field f = layout.get(r.get("field"));
            assertThat(f.getStart()).as(f.getName() + " start").isEqualTo(Integer.parseInt(r.get("start")));
            assertThat(f.getLength()).as(f.getName() + " length").isEqualTo(Integer.parseInt(r.get("length")));
            assertThat(f.picture()).as(f.getName() + " picture").isEqualTo(r.get("picture"));
        }
    }

    @Then("File-AID validate of {word} with copybook {word} reports {int} invalid record(s)")
    public void validate(String dsn, String member, int count) throws CopybookException {
        List<String> problems = FileAid.forCopybook(member).validate(LabPaths.dataset(dsn));
        ctx.scratch.put("problems", problems);
        problems.forEach(ctx.scenario::log);
        assertThat(problems).hasSize(count);
    }

    @Then("the invalid record report mentions {string}")
    @SuppressWarnings("unchecked")
    public void problemMentions(String text) {
        assertThat((List<String>) ctx.scratch.get("problems")).anyMatch(p -> p.contains(text));
    }

    @When("File-AID edit sets {word} to {string} for account {word} in {word}")
    public void edit(String field, String value, String acct, String dsn) throws CopybookException {
        int n = FileAid.forCopybook("ACCTREC").edit(LabPaths.dataset(dsn), "ACCT-ID", acct, field, value);
        assertThat(n).as("records changed by edit").isEqualTo(1);
    }

    @When("File-AID compares {word} with {word} on {word}")
    public void compare(String oldDsn, String newDsn, String key) throws CopybookException {
        CompareReport r = FileAid.forCopybook("ACCTREC").compare(LabPaths.dataset(oldDsn), LabPaths.dataset(newDsn), key);
        ctx.scratch.put("compare", r);
        ctx.scenario.log(r.summary());
    }

    private CompareReport report() {
        return (CompareReport) ctx.scratch.get("compare");
    }

    @Then("the compare shows exactly these changed accounts:")
    public void changedAccounts(List<String> accounts) {
        assertThat(report().getChangedKeys()).containsExactlyElementsOf(accounts);
    }

    @Then("the compare shows no inserted or deleted records")
    public void noInsertDelete() {
        assertThat(report().getInserted()).isEmpty();
        assertThat(report().getDeleted()).isEmpty();
    }

    @Then("the compare shows {word} changed from {string} to {string} for account {word}")
    public void fieldChanged(String field, String from, String to, String acct) {
        FieldChange c = report().changesFor(acct).stream().filter(x -> x.field().equals(field)).findFirst()
                .orElseThrow(() -> new AssertionError(field + " did not change for " + acct));
        assertThat(String.valueOf(c.oldValue())).isEqualTo(from);
        assertThat(String.valueOf(c.newValue())).isEqualTo(to);
    }

    @Then("File-AID select on {word} where {word} is {string} returns:")
    public void select(String dsn, String field, String value, List<String> expected) throws CopybookException {
        List<Map<String, Object>> hits = FileAid.forCopybook("ACCTREC").select(LabPaths.dataset(dsn), Map.of(field, value));
        assertThat(hits.stream().map(h -> (String) h.get("ACCT-ID")).toList()).containsExactlyElementsOf(expected);
    }
}
