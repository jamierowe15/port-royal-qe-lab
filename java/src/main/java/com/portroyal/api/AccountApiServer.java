package com.portroyal.api;

import com.portroyal.util.Json;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.math.BigDecimal;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Port Royal Account API - a REST facade over the host data, playing the role
 * z/OS Connect plays in front of CICS/IMS/DB2 at a bank.
 *
 *   GET  /api/v1/health
 *   GET  /api/v1/accounts/{acctId}                    (TELLER, READONLY)
 *   POST /api/v1/accounts/{acctId}/holds  {"amount"}  (TELLER)
 *   GET  /api/v1/customers/{custId}                   (IMS CUSTDB: GU + GNP)
 *   GET  /api/v1/customers/{custId}/credit-summary    (calls the external credit bureau)
 *
 * Auth: "Authorization: Bearer qe-teller-token" or "Bearer qe-readonly-token" (lab-only tokens).
 */
public final class AccountApiServer {
    private static final Pattern ACCT = Pattern.compile("^/api/v1/accounts/([^/]+)$");
    private static final Pattern HOLDS = Pattern.compile("^/api/v1/accounts/([^/]+)/holds$");
    private static final Pattern CUST = Pattern.compile("^/api/v1/customers/([^/]+)$");
    private static final Pattern CREDIT = Pattern.compile("^/api/v1/customers/([^/]+)/credit-summary$");
    private static final Pattern ACCT_ID = Pattern.compile("^A\\d{9}$");
    private static final Pattern CUST_ID = Pattern.compile("^C\\d{7}$");
    private static final Map<String, String> TOKENS = Map.of(
            "qe-teller-token", "TELLER",
            "qe-readonly-token", "READONLY");

    private final AccountService service;
    private final String bureauUrl;
    private final HttpClient http = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(2))
            .proxy(java.net.ProxySelector.of(null))
            .build();
    private HttpServer server;

    public AccountApiServer(AccountService service, String bureauUrl) {
        this.service = service;
        this.bureauUrl = bureauUrl;
    }

    public AccountApiServer start(int port) throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", port), 0);
        server.createContext("/api/v1/", this::handle);
        server.setExecutor(Executors.newFixedThreadPool(16));
        server.start();
        return this;
    }

    public int port() {
        return server.getAddress().getPort();
    }

    public void stop() {
        if (server != null) {
            server.stop(0);
        }
    }

    private static final class ApiError extends Exception {
        final int status;
        final String code;

        ApiError(int status, String code, String message) {
            super(message);
            this.status = status;
            this.code = code;
        }
    }

    private void handle(HttpExchange ex) throws IOException {
        String cid = Optional.ofNullable(ex.getRequestHeaders().getFirst("X-Correlation-ID"))
                .filter(s -> s.matches("[A-Za-z0-9-]{1,64}")).orElse(UUID.randomUUID().toString());
        ex.getResponseHeaders().set("X-Correlation-ID", cid);
        ex.getResponseHeaders().set("X-Content-Type-Options", "nosniff");
        ex.getResponseHeaders().set("Cache-Control", "no-store");
        try {
            Object body = route(ex);
            send(ex, ex.getRequestMethod().equals("POST") ? 201 : 200, body);
        } catch (ApiError e) {
            Map<String, Object> err = new LinkedHashMap<>();
            err.put("code", e.code);
            err.put("message", e.getMessage());
            err.put("correlationId", cid);
            send(ex, e.status, err);
        } catch (Exception e) {
            Map<String, Object> err = new LinkedHashMap<>();
            err.put("code", "SYS500");
            err.put("message", "internal error");
            err.put("correlationId", cid);
            send(ex, 500, err);
        } finally {
            ex.close();
        }
    }

    private Object route(HttpExchange ex) throws Exception {
        String path = ex.getRequestURI().getPath();
        String method = ex.getRequestMethod();
        if (path.equals("/api/v1/health")) {
            requireMethod(method, "GET");
            return Map.of("status", "UP", "service", "port-royal-account-api", "hlq", service.getHlq());
        }
        String role = authenticate(ex);
        Matcher m;
        if ((m = HOLDS.matcher(path)).matches()) {
            requireMethod(method, "POST");
            if (!"TELLER".equals(role)) {
                throw new ApiError(403, "AUTH403", "role " + role + " may not place holds");
            }
            return placeHold(validAcct(m.group(1)), readBody(ex));
        }
        if ((m = ACCT.matcher(path)).matches()) {
            requireMethod(method, "GET");
            String id = validAcct(m.group(1));
            return service.accountJson(service.account(id)
                    .orElseThrow(() -> new ApiError(404, "ACCT404", "account " + id + " not found")));
        }
        if ((m = CREDIT.matcher(path)).matches()) {
            requireMethod(method, "GET");
            return creditSummary(validCust(m.group(1)));
        }
        if ((m = CUST.matcher(path)).matches()) {
            requireMethod(method, "GET");
            String id = validCust(m.group(1));
            return service.customer(id)
                    .orElseThrow(() -> new ApiError(404, "CUST404", "customer " + id + " not found"));
        }
        throw new ApiError(404, "NOTFOUND", "no route for " + path);
    }

    private static void requireMethod(String actual, String expected) throws ApiError {
        if (!actual.equals(expected)) {
            throw new ApiError(405, "METHOD405", actual + " not allowed");
        }
    }

    private static String authenticate(HttpExchange ex) throws ApiError {
        String h = ex.getRequestHeaders().getFirst("Authorization");
        if (h == null || !h.startsWith("Bearer ")) {
            throw new ApiError(401, "AUTH401", "missing bearer token");
        }
        String role = TOKENS.get(h.substring(7).trim());
        if (role == null) {
            throw new ApiError(401, "AUTH401", "invalid token");
        }
        return role;
    }

    private static String validAcct(String id) throws ApiError {
        if (!ACCT_ID.matcher(id).matches()) {
            throw new ApiError(400, "ACCT400", "account id must be 'A' followed by 9 digits");
        }
        return id;
    }

    private static String validCust(String id) throws ApiError {
        if (!CUST_ID.matcher(id).matches()) {
            throw new ApiError(400, "CUST400", "customer id must be 'C' followed by 7 digits");
        }
        return id;
    }

    private static Map<String, Object> readBody(HttpExchange ex) throws ApiError, IOException {
        String ct = Optional.ofNullable(ex.getRequestHeaders().getFirst("Content-Type")).orElse("");
        if (!ct.startsWith("application/json")) {
            throw new ApiError(415, "MEDIA415", "Content-Type must be application/json");
        }
        try (InputStream in = ex.getRequestBody()) {
            byte[] b = in.readNBytes(16_384);
            return Json.parseObject(new String(b, StandardCharsets.UTF_8));
        } catch (IllegalArgumentException e) {
            throw new ApiError(400, "JSON400", "malformed JSON: " + e.getMessage());
        }
    }

    private Map<String, Object> placeHold(String acctId, Map<String, Object> body) throws Exception {
        Object raw = body.get("amount");
        if (!(raw instanceof BigDecimal amount) || amount.signum() <= 0 || amount.scale() > 2) {
            throw new ApiError(400, "HOLD400", "amount must be a positive number with at most 2 decimals");
        }
        Map<String, Object> a = service.account(acctId)
                .orElseThrow(() -> new ApiError(404, "ACCT404", "account " + acctId + " not found"));
        if (!"A".equals(a.get("ACCT-STATUS"))) {
            throw new ApiError(409, "HOLD409", "account is " + AccountService.statusText((String) a.get("ACCT-STATUS")));
        }
        BigDecimal available = service.available(a);
        if (amount.compareTo(available) > 0) {                 // BR-04: equal to available is allowed
            throw new ApiError(422, "HOLD422", "amount exceeds available funds " + available);
        }
        String holdId = service.placeHold(acctId, amount);
        Map<String, Object> j = new LinkedHashMap<>();
        j.put("holdId", holdId);
        j.put("acctId", acctId);
        j.put("amount", amount.setScale(2));
        j.put("availableAfter", available.subtract(amount));
        return j;
    }

    private Map<String, Object> creditSummary(String custId) throws Exception {
        if (service.customer(custId).isEmpty()) {
            throw new ApiError(404, "CUST404", "customer " + custId + " not found");
        }
        HttpResponse<String> r;
        try {
            r = http.send(HttpRequest.newBuilder(URI.create(bureauUrl + "/bureau/v2/score/" + custId))
                    .timeout(Duration.ofSeconds(2))
                    .header("X-Api-Key", "lab-bureau-key")
                    .header("Accept", "application/json")
                    .GET().build(), HttpResponse.BodyHandlers.ofString());
        } catch (IOException e) {
            throw new ApiError(503, "DEP503", "credit bureau unavailable");
        }
        if (r.statusCode() == 404) {
            throw new ApiError(404, "BUREAU404", "no bureau file for " + custId);
        }
        if (r.statusCode() != 200) {
            throw new ApiError(503, "DEP503", "credit bureau returned " + r.statusCode());
        }
        Map<String, Object> b;
        try {
            b = Json.parseObject(r.body());
        } catch (IllegalArgumentException e) {
            throw new ApiError(502, "DEP502", "credit bureau sent an invalid response");
        }
        if (!(b.get("score") instanceof BigDecimal scoreValue)) {
            throw new ApiError(502, "DEP502", "credit bureau response has no score");
        }
        int score = scoreValue.intValue();
        Map<String, Object> j = new LinkedHashMap<>();
        j.put("custId", custId);
        j.put("score", score);
        j.put("riskTier", score >= 720 ? "LOW" : score >= 620 ? "MEDIUM" : "HIGH");
        j.put("source", "BUREAU");
        j.put("reportDate", b.get("reportDate"));
        return j;
    }

    private static void send(HttpExchange ex, int status, Object body) throws IOException {
        byte[] b = Json.write(body).getBytes(StandardCharsets.UTF_8);
        ex.getResponseHeaders().set("Content-Type", "application/json; charset=utf-8");
        ex.sendResponseHeaders(status, b.length);
        try (OutputStream os = ex.getResponseBody()) {
            os.write(b);
        }
    }
}
