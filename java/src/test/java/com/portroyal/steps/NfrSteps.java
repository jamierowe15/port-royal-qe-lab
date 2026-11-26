package com.portroyal.steps;

import com.portroyal.support.LabEnvironment;
import com.portroyal.support.ScenarioContext;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;

import java.net.ProxySelector;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

public class NfrSteps {
    private final ScenarioContext ctx;
    private final HttpClient http = HttpClient.newBuilder()
            .proxy(ProxySelector.of(null))
            .followRedirects(HttpClient.Redirect.NEVER)
            .connectTimeout(Duration.ofSeconds(5)).build();

    public NfrSteps(ScenarioContext ctx) {
        this.ctx = ctx;
    }

    @When("{int} concurrent clients each send {int} account inquiries")
    public void load(int clients, int each) throws Exception {
        List<Long> latencies = Collections.synchronizedList(new ArrayList<>());
        AtomicInteger failures = new AtomicInteger();
        HttpRequest req = HttpRequest.newBuilder(URI.create(LabEnvironment.apiBase() + "/api/v1/accounts/A000000001"))
                .header("Authorization", "Bearer qe-teller-token").timeout(Duration.ofSeconds(5)).GET().build();
        ExecutorService pool = Executors.newFixedThreadPool(clients);
        List<Future<?>> futures = new ArrayList<>();
        for (int c = 0; c < clients; c++) {
            futures.add(pool.submit(() -> {
                for (int i = 0; i < each; i++) {
                    long t0 = System.nanoTime();
                    try {
                        HttpResponse<String> r = http.send(req, HttpResponse.BodyHandlers.ofString());
                        if (r.statusCode() != 200) {
                            failures.incrementAndGet();
                        }
                    } catch (Exception e) {
                        failures.incrementAndGet();
                    }
                    latencies.add((System.nanoTime() - t0) / 1_000_000);
                }
                return null;
            }));
        }
        for (Future<?> f : futures) {
            f.get();
        }
        pool.shutdown();
        pool.awaitTermination(30, TimeUnit.SECONDS);
        List<Long> sorted = new ArrayList<>(latencies);
        Collections.sort(sorted);
        long p95 = sorted.get((int) Math.ceil(sorted.size() * 0.95) - 1);
        long p50 = sorted.get(sorted.size() / 2);
        ctx.scratch.put("p95", p95);
        ctx.scratch.put("failures", failures.get());
        ctx.scenario.log(String.format("requests=%d failures=%d p50=%dms p95=%dms max=%dms",
                sorted.size(), failures.get(), p50, p95, sorted.get(sorted.size() - 1)));
    }

    @Then("no request failed")
    public void noFailures() {
        assertThat(ctx.scratch.get("failures")).isEqualTo(0);
    }

    @Then("the 95th percentile response time is under {int} ms")
    public void p95(int ms) {
        assertThat((Long) ctx.scratch.get("p95")).isLessThan(ms);
    }

    @When("a user signs on to PRTN3270 over HTTP")
    public void signOnRaw() throws Exception {
        HttpResponse<String> r = http.send(HttpRequest.newBuilder(URI.create(LabEnvironment.hostBase() + "/signon"))
                .header("Content-Type", "application/x-www-form-urlencoded")
                .POST(HttpRequest.BodyPublishers.ofString("userid=QEUSER1&password=PORT2026")).build(),
                HttpResponse.BodyHandlers.ofString());
        assertThat(r.statusCode()).isEqualTo(303);
        ctx.scratch.put("cookie", r.headers().firstValue("Set-Cookie").orElse(""));
    }

    @Then("the session cookie has the HttpOnly and SameSite=Strict attributes")
    public void cookie() {
        String c = (String) ctx.scratch.get("cookie");
        ctx.scenario.log("Set-Cookie: " + c.replaceAll("=[0-9a-f-]{36}", "=<redacted>"));
        assertThat(c).startsWith("PRSESSION=").contains("HttpOnly").contains("SameSite=Strict");
    }
}
