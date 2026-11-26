package com.portroyal.steps;

import com.deque.html.axecore.results.Results;
import com.deque.html.axecore.results.Rule;
import com.deque.html.axecore.selenium.AxeBuilder;
import com.portroyal.pages.AccountInquiryScreen;
import com.portroyal.pages.AnyScreen;
import com.portroyal.pages.CustomerInquiryScreen;
import com.portroyal.pages.JobStatusScreen;
import com.portroyal.pages.MenuScreen;
import com.portroyal.pages.SignOnScreen;
import com.portroyal.support.Browser;
import com.portroyal.support.LabEnvironment;
import com.portroyal.support.ScenarioContext;
import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

public class HostSteps {
    private final ScenarioContext ctx;

    public HostSteps(ScenarioContext ctx) {
        this.ctx = ctx;
    }

    private AnyScreen screen() {
        return new AnyScreen(ctx.driver);
    }

    private void browser() {
        if (ctx.driver == null) {
            ctx.driver = Browser.chrome();
        }
    }

    @Given("I am on the PRTN3270 sign-on screen")
    public void signOnScreen() {
        browser();
        new SignOnScreen(ctx.driver).open(LabEnvironment.hostBase());
    }

    @When("I sign on as {word} with password {word}")
    public void signOn(String user, String password) {
        new SignOnScreen(ctx.driver).signOn(user, password);
    }

    @When("I select menu option {word}")
    public void option(String option) {
        new MenuScreen(ctx.driver).select(option);
    }

    @When("I inquire on account {word}")
    public void inquireAccount(String acct) {
        new AccountInquiryScreen(ctx.driver).inquire(acct);
    }

    @When("I inquire on customer {word}")
    public void inquireCustomer(String cust) {
        new CustomerInquiryScreen(ctx.driver).inquire(cust);
    }

    @When("I press F3")
    public void pf3() {
        screen().pressF3();
    }

    @When("I open {string}")
    public void open(String path) {
        browser();
        ctx.driver.get(LabEnvironment.hostBase() + path);
    }

    @When("I open {string} without signing on")
    public void openDirect(String path) {
        ctx.driver.manage().deleteAllCookies();
        open(path);
    }

    @Then("the screen {word} is displayed")
    public void screenIs(String id) {
        assertThat(screen().screenId()).isEqualTo(id);
    }

    @Then("the signed-on user is {word}")
    public void user(String user) {
        assertThat(screen().signedOnUser()).isEqualTo(user);
    }

    @Then("the message line shows {string}")
    public void message(String msg) {
        assertThat(screen().message()).isEqualTo(msg);
    }

    @Then("the account field {word} shows {string}")
    public void accountField(String field, String value) {
        assertThat(new AccountInquiryScreen(ctx.driver).field(field)).isEqualTo(value);
    }

    @Then("the customer account list shows:")
    public void customerAccounts(List<String> accounts) {
        assertThat(new CustomerInquiryScreen(ctx.driver).accountIds()).containsExactlyElementsOf(accounts);
    }

    @Then("the job status shows MAXCC {string} and step {string} RC {string}")
    public void jobStatus(String maxcc, String step, String rc) {
        JobStatusScreen s = new JobStatusScreen(ctx.driver);
        assertThat(s.maxcc()).isEqualTo(maxcc);
        assertThat(s.stepRc(step)).isEqualTo(rc);
    }

    @Then("the page has no serious or critical accessibility violations")
    public void accessibility() {
        Results results = new AxeBuilder().withTags(List.of("wcag2a", "wcag2aa", "wcag21aa")).analyze(ctx.driver);
        List<Rule> violations = results.getViolations();
        violations.forEach(v -> ctx.scenario.log(v.getImpact() + " " + v.getId() + ": " + v.getHelp()));
        assertThat(violations.stream().filter(v -> "serious".equals(v.getImpact()) || "critical".equals(v.getImpact())))
                .as("serious/critical axe-core violations")
                .isEmpty();
    }
}
