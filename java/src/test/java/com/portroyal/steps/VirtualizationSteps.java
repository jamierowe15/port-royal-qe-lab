package com.portroyal.steps;

import com.github.tomakehurst.wiremock.WireMockServer;
import com.portroyal.support.LabEnvironment;
import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.equalTo;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.getRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.okJson;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;

/** Stubs for the virtual credit bureau (GET /bureau/v2/score/{custId}). */
public class VirtualizationSteps {

    private static WireMockServer bureau() {
        return LabEnvironment.bureau();
    }

    private static String url(String cust) {
        return "/bureau/v2/score/" + cust;
    }

    @Given("the virtual credit bureau returns score {int} for customer {word}")
    public void score(int score, String cust) {
        bureau().stubFor(get(urlEqualTo(url(cust)))
                .willReturn(okJson("{\"custId\":\"" + cust + "\",\"score\":" + score + ",\"reportDate\":\"2026-11-25\"}")));
    }

    @Given("the virtual credit bureau fails with HTTP {int} for customer {word}")
    public void fails(int status, String cust) {
        bureau().stubFor(get(urlEqualTo(url(cust))).willReturn(aResponse().withStatus(status).withBody("upstream error")));
    }

    @Given("the virtual credit bureau answers after {int} ms for customer {word}")
    public void slow(int delayMs, String cust) {
        bureau().stubFor(get(urlEqualTo(url(cust)))
                .willReturn(okJson("{\"custId\":\"" + cust + "\",\"score\":700}").withFixedDelay(delayMs)));
    }

    @Given("the virtual credit bureau returns malformed JSON for customer {word}")
    public void malformed(String cust) {
        bureau().stubFor(get(urlEqualTo(url(cust))).willReturn(aResponse().withStatus(200)
                .withHeader("Content-Type", "application/json").withBody("{\"score\": 7")));
    }

    @Given("the virtual credit bureau has no file for customer {word}")
    public void noFile(String cust) {
        bureau().stubFor(get(urlEqualTo(url(cust))).willReturn(aResponse().withStatus(404)));
    }

    @Then("the virtual credit bureau received {int} request(s) for customer {word} with API key {string}")
    public void verify(int n, String cust, String key) {
        bureau().verify(n, getRequestedFor(urlEqualTo(url(cust))).withHeader("X-Api-Key", equalTo(key)));
    }
}
