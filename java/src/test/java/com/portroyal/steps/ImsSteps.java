package com.portroyal.steps;

import com.portroyal.ims.ImsLoader;
import com.portroyal.ims.Segment;
import com.portroyal.support.ScenarioContext;
import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;

public class ImsSteps {
    private final ScenarioContext ctx;

    public ImsSteps(ScenarioContext ctx) {
        this.ctx = ctx;
    }

    @Given("the IMS CUSTDB is loaded from the batch outputs")
    public void load() throws Exception {
        ctx.ims = ImsLoader.loadCustdb(BatchSteps.HLQ);
        ctx.pcb = ctx.ims.pcb();
    }

    private void log() {
        ctx.scenario.log(ctx.pcb.toString());
    }

    @When("I issue GU with SSA {string}")
    public void gu(String ssa) throws Exception {
        ctx.segment = ctx.ims.gu(ctx.pcb, ssa);
        log();
    }

    @When("I issue GU with SSAs {string}, {string}, {string}")
    public void guPath(String a, String b, String c) throws Exception {
        ctx.segment = ctx.ims.gu(ctx.pcb, a, b, c);
        log();
    }

    @When("I issue GHU with SSA {string}")
    public void ghu(String ssa) throws Exception {
        ctx.segment = ctx.ims.ghu(ctx.pcb, ssa);
        log();
    }

    @When("I issue GNP with SSA {string} until the status is not blank")
    public void gnpLoop(String ssa) throws Exception {
        List<String> keys = new ArrayList<>();
        Optional<Segment> s;
        while ((s = ctx.ims.gnp(ctx.pcb, ssa)).isPresent()) {
            keys.add(s.get().key());
            log();
        }
        log();
        ctx.scratch.put("keys", keys);
    }

    @When("I read the whole database with unqualified GN calls")
    public void readAll() throws Exception {
        var pcb = ctx.ims.pcb();
        int n = 0;
        while (ctx.ims.gn(pcb).isPresent()) {
            n++;
        }
        ctx.scratch.put("count", n);
        ctx.scratch.put("finalStatus", pcb.getStatus());
    }

    @When("I insert a CUSTOMER segment with CUSTID {word}")
    public void insertRoot(String custId) throws Exception {
        ctx.ims.isrt(ctx.pcb, "CUSTOMER", Map.of("CUSTID", custId, "NAME", "DUPLICATE TEST"));
        log();
    }

    @When("I replace field {word} with {string}")
    public void repl(String field, String value) {
        ctx.ims.repl(ctx.pcb, Map.of(field, value));
        log();
    }

    @When("I delete the held segment")
    public void dlet() {
        ctx.ims.dlet(ctx.pcb);
        log();
        assertThat(ctx.pcb.getStatus()).isEqualTo("  ");
    }

    @Then("the PCB status code is {string}")
    public void status(String expected) {
        assertThat(ctx.pcb.getStatus()).as("PCB status").isEqualTo(expected);
    }

    @Then("the segment returned is {word} with key {word}")
    public void segment(String name, String key) {
        assertThat(ctx.segment).isPresent();
        assertThat(ctx.segment.get().name()).isEqualTo(name);
        assertThat(ctx.segment.get().key()).isEqualTo(key);
    }

    @Then("the segment field {word} is {string}")
    public void segmentField(String field, String value) {
        assertThat(ctx.segment).isPresent();
        assertThat(ctx.segment.get().get(field)).isEqualTo(value);
    }

    @Then("the PCB key feedback is {string}")
    public void keyFeedback(String kfb) {
        assertThat(ctx.pcb.getKeyFeedback()).isEqualTo(kfb);
    }

    @Then("the keys returned are:")
    @SuppressWarnings("unchecked")
    public void keys(List<String> expected) {
        assertThat((List<String>) ctx.scratch.get("keys")).containsExactlyElementsOf(expected);
    }

    @Then("{int} segments were returned before status {string}")
    public void counted(int n, String status) {
        assertThat(ctx.scratch.get("count")).isEqualTo(n);
        assertThat(ctx.scratch.get("finalStatus")).isEqualTo(status);
    }

    @Then("the database has {int} TXN segments under account {word}")
    public void txnUnder(int n, String acct) {
        long c = ctx.ims.hierarchicSequence().stream()
                .filter(s -> s.name().equals("TXN") && s.parent().key().equals(acct)).count();
        assertThat(c).isEqualTo(n);
    }

    @Then("the database has {int} {word} segments")
    public void segCount(int n, String seg) {
        assertThat(ctx.ims.count(seg)).isEqualTo(n);
    }
}
