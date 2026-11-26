package com.portroyal.steps;

import com.portroyal.support.LabEnvironment;
import com.portroyal.support.ScenarioContext;
import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import io.restassured.http.ContentType;
import io.restassured.path.json.config.JsonPathConfig;
import io.restassured.specification.RequestSpecification;

import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static io.restassured.RestAssured.given;
import static io.restassured.module.jsv.JsonSchemaValidator.matchesJsonSchemaInClasspath;
import static org.assertj.core.api.Assertions.assertThat;

public class ApiSteps {
    private final ScenarioContext ctx;

    public ApiSteps(ScenarioContext ctx) {
        this.ctx = ctx;
    }

    /** A fresh request for every call, carrying the scenario's headers (auth, correlation id). */
    private RequestSpecification spec() {
        ctx.request = given().baseUri(LabEnvironment.apiBase()).accept(ContentType.JSON).headers(headers());
        return ctx.request;
    }

    @SuppressWarnings("unchecked")
    private Map<String, String> headers() {
        return (Map<String, String>) ctx.scratch.computeIfAbsent("headers", k -> new LinkedHashMap<String, String>());
    }

    @Given("I am authenticated as {}")
    public void authenticate(String who) {
        Map<String, String> h = headers();
        h.remove("Authorization");
        switch (who) {
            case "a teller" -> h.put("Authorization", "Bearer qe-teller-token");
            case "a read-only user" -> h.put("Authorization", "Bearer qe-readonly-token");
            case "a forged token" -> h.put("Authorization", "Bearer eyJhbGciOiJub25lIn0.forged.");
            case "nobody" -> { }
            default -> throw new IllegalArgumentException("unknown persona " + who);
        }
    }

    @Given("the request carries correlation id {string}")
    public void correlation(String id) {
        headers().put("X-Correlation-ID", id);
    }

    @When("I GET {string}")
    public void get(String path) {
        ctx.response = spec().when().get(path);
        ctx.scenario.log("GET " + path + " -> " + ctx.response.statusCode() + " " + ctx.response.asString());
    }

    @When("I POST {string} with JSON:")
    public void postJson(String path, String body) {
        ctx.response = spec().contentType(ContentType.JSON).body(body).when().post(path);
        ctx.scenario.log("POST " + path + " " + body.trim() + " -> " + ctx.response.statusCode() + " " + ctx.response.asString());
    }

    @When("I POST {string} as {string} with body {string}")
    public void postTyped(String path, String contentType, String body) {
        ctx.response = spec().contentType(contentType).body(body).when().post(path);
    }

    @When("I send {word} to {string}")
    public void send(String method, String path) {
        ctx.response = spec().when().request(method, path);
        ctx.scenario.log(method + " " + path + " -> " + ctx.response.statusCode());
    }

    @Then("the response status is {int}")
    public void status(int status) {
        assertThat(ctx.response.statusCode()).as("HTTP status, body: " + ctx.response.asString()).isEqualTo(status);
    }

    @Then("the response matches the {string} JSON schema")
    public void schema(String name) {
        ctx.response.then().assertThat().body(matchesJsonSchemaInClasspath("schemas/" + name + ".json"));
    }

    @Then("the response field {string} is {string}")
    public void fieldIs(String path, String value) {
        assertThat(ctx.response.jsonPath().getString(path)).isEqualTo(value);
    }

    @Then("the response field {string} matches {string}")
    public void fieldMatches(String path, String regex) {
        assertThat(ctx.response.jsonPath().getString(path)).matches(regex);
    }

    @Then("the response field {string} equals {bigdecimal}")
    public void fieldEquals(String path, BigDecimal value) {
        Object v = ctx.response.jsonPath(JsonPathConfig.jsonPathConfig()
                .numberReturnType(JsonPathConfig.NumberReturnType.BIG_DECIMAL)).get(path);
        assertThat(new BigDecimal(String.valueOf(v))).isEqualByComparingTo(value);
    }

    @Then("the response list {string} is:")
    public void list(String path, List<String> expected) {
        assertThat(ctx.response.jsonPath().getList(path, String.class)).containsExactlyElementsOf(expected);
    }

    @Then("the error code is {word}")
    public void errorCode(String code) {
        assertThat(ctx.response.jsonPath().getString("code")).isEqualTo(code);
    }

    @Then("the response header {string} is {string}")
    public void header(String name, String value) {
        assertThat(ctx.response.getHeader(name)).isEqualTo(value);
    }

    @Then("the response body does not contain {string}")
    public void bodyNotContains(String text) {
        assertThat(ctx.response.asString()).doesNotContain(text);
    }

    @Then("the response time is under {long} ms")
    public void time(long ms) {
        assertThat(ctx.response.getTime()).isLessThan(ms);
    }
}
