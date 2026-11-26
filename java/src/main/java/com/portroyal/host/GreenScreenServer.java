package com.portroyal.host;

import com.portroyal.api.AccountService;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.io.OutputStream;
import java.math.BigDecimal;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;

/**
 * PRTN3270 - a web-delivered 3270 "green screen" for the Port Royal host,
 * like the browser-based terminal emulators banks put in front of CICS.
 * Selenium drives it in the host automation suite.
 *
 * Screens: PRSGN00 sign-on, PRMNU00 main menu, PRACT00 account inquiry,
 *          PRCUS00 customer inquiry (IMS), PRJOB00 batch job status.
 * Lab credentials: QEUSER1 / PORT2026
 */
public final class GreenScreenServer {
    private static final Map<String, String> USERS = Map.of("QEUSER1", "PORT2026", "QEUSER2", "ROYAL2026");
    private static final String COOKIE = "PRSESSION";

    private final AccountService service;
    private final Map<String, String> sessions = new ConcurrentHashMap<>();
    private HttpServer server;

    public GreenScreenServer(AccountService service) {
        this.service = service;
    }

    public GreenScreenServer start(int port) throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", port), 0);
        server.createContext("/", this::handle);
        server.setExecutor(Executors.newFixedThreadPool(8));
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

    // ------------------------------------------------------------------ routing

    private void handle(HttpExchange ex) throws IOException {
        try {
            String path = ex.getRequestURI().getPath();
            Map<String, String> q = params(ex);
            String user = currentUser(ex);
            switch (path) {
                case "/" -> {
                    if (user != null) {
                        redirect(ex, "/menu");
                    } else {
                        html(ex, signon("", ""));
                    }
                }
                case "/signon" -> signonPost(ex, q);
                case "/signoff" -> {
                    sessionId(ex).ifPresent(sessions::remove);
                    ex.getResponseHeaders().add("Set-Cookie", COOKIE + "=; Path=/; Max-Age=0");
                    html(ex, signon("", "PRS010I YOU ARE SIGNED OFF"));
                }
                case "/menu", "/acct", "/cust", "/jobs" -> {
                    if (user == null) {
                        html(ex, signon("", "PRS003E SESSION EXPIRED - PLEASE SIGN ON"));
                        return;
                    }
                    if ("3".equals(q.get("pf"))) {
                        redirect(ex, path.equals("/menu") ? "/signoff" : "/menu");
                        return;
                    }
                    switch (path) {
                        case "/menu" -> menu(ex, user, q);
                        case "/acct" -> acct(ex, user, q);
                        case "/cust" -> cust(ex, user, q);
                        default -> jobs(ex, user);
                    }
                }
                default -> {
                    ex.sendResponseHeaders(404, -1);
                }
            }
        } catch (Exception e) {
            html(ex, screen("PRERR00", "SYSTEM ERROR", "SYSTEM", "<p>ABEND IN TRANSACTION</p>",
                    "PRE999S " + e.getClass().getSimpleName().toUpperCase(), false));
        } finally {
            ex.close();
        }
    }

    private void signonPost(HttpExchange ex, Map<String, String> q) throws IOException {
        String userid = q.getOrDefault("userid", "").trim().toUpperCase();
        String password = q.getOrDefault("password", "");
        if (userid.isEmpty() || password.isEmpty()) {
            html(ex, signon(userid, "PRS002E USERID AND PASSWORD ARE REQUIRED"));
            return;
        }
        if (!password.equals(USERS.get(userid))) {
            html(ex, signon(userid, "PRS001E INVALID USERID OR PASSWORD"));
            return;
        }
        String sid = UUID.randomUUID().toString();
        sessions.put(sid, userid);
        ex.getResponseHeaders().add("Set-Cookie", COOKIE + "=" + sid + "; Path=/; HttpOnly; SameSite=Strict");
        redirect(ex, "/menu");
    }

    private void menu(HttpExchange ex, String user, Map<String, String> q) throws IOException {
        String opt = q.getOrDefault("option", "").trim().toUpperCase();
        String msg = "";
        switch (opt) {
            case "" -> { }
            case "1" -> { redirect(ex, "/acct"); return; }
            case "2" -> { redirect(ex, "/cust"); return; }
            case "3" -> { redirect(ex, "/jobs"); return; }
            case "X" -> { redirect(ex, "/signoff"); return; }
            default -> msg = "PRM001E INVALID OPTION '" + esc(opt) + "'";
        }
        String body = """
            <pre class="row">  1  ACCOUNT INQUIRY        (ACCTREC / ACCT.MASTER)</pre>
            <pre class="row">  2  CUSTOMER INQUIRY       (IMS CUSTDB)</pre>
            <pre class="row">  3  BATCH JOB STATUS       (PRACCTD)</pre>
            <pre class="row">  X  SIGN OFF</pre>
            <form method="get" action="/menu">
              <label for="option">OPTION ===&gt;</label>
              <input id="option" name="option" maxlength="1" size="2" autofocus autocomplete="off">
              <button id="enter" type="submit">ENTER</button>
              <button id="pf3" type="submit" name="pf" value="3">PF3=SIGN OFF</button>
            </form>
            """;
        html(ex, screen("PRMNU00", "PORT ROYAL DEPOSITS - MAIN MENU", user, body, msg, true));
    }

    private void acct(HttpExchange ex, String user, Map<String, String> q) throws Exception {
        String acctId = q.getOrDefault("acct", "").trim().toUpperCase();
        String msg = "";
        StringBuilder detail = new StringBuilder();
        if (!acctId.isEmpty()) {
            if (!acctId.matches("A\\d{9}")) {
                msg = "PRA400E ACCOUNT NUMBER MUST BE 'A' + 9 DIGITS";
            } else {
                Optional<Map<String, Object>> a = service.account(acctId);
                if (a.isEmpty()) {
                    msg = "PRA404E ACCOUNT " + acctId + " NOT FOUND";
                } else {
                    Map<String, Object> r = a.get();
                    Map<String, String> f = new LinkedHashMap<>();
                    f.put("f-acct-name", (String) r.get("ACCT-NAME"));
                    f.put("f-cust-id", (String) r.get("ACCT-CUST-ID"));
                    f.put("f-type", (String) r.get("ACCT-TYPE"));
                    f.put("f-status", AccountService.statusText((String) r.get("ACCT-STATUS")));
                    f.put("f-balance", money((BigDecimal) r.get("ACCT-BAL")));
                    f.put("f-od-limit", money((BigDecimal) r.get("ACCT-OD-LIMIT")));
                    f.put("f-available", money(service.available(r)));
                    f.put("f-last-txn", (String) r.get("ACCT-LAST-TXN-DATE"));
                    String[] labels = {"NAME", "CUSTOMER", "TYPE", "STATUS", "BALANCE", "OD LIMIT", "AVAILABLE", "LAST TXN"};
                    int i = 0;
                    detail.append("<dl class=\"fields\">");
                    for (Map.Entry<String, String> e : f.entrySet()) {
                        detail.append("<dt>").append(labels[i++]).append(" . . :</dt><dd id=\"")
                              .append(e.getKey()).append("\">").append(esc(e.getValue())).append("</dd>");
                    }
                    detail.append("</dl>");
                    msg = "PRA000I ACCOUNT DISPLAYED";
                }
            }
        }
        String body = """
            <form method="get" action="/acct">
              <label for="acct">ACCOUNT NUMBER ===&gt;</label>
              <input id="acct" name="acct" maxlength="10" size="11" value="%s" autofocus autocomplete="off">
              <button id="enter" type="submit">ENTER</button>
              <button id="pf3" type="submit" name="pf" value="3">PF3=RETURN</button>
            </form>
            %s
            """.formatted(esc(acctId), detail);
        html(ex, screen("PRACT00", "ACCOUNT INQUIRY", user, body, msg, true));
    }

    private void cust(HttpExchange ex, String user, Map<String, String> q) throws Exception {
        String custId = q.getOrDefault("cust", "").trim().toUpperCase();
        String msg = "";
        StringBuilder detail = new StringBuilder();
        if (!custId.isEmpty()) {
            if (!custId.matches("C\\d{7}")) {
                msg = "PRC400E CUSTOMER NUMBER MUST BE 'C' + 7 DIGITS";
            } else {
                Optional<Map<String, Object>> c = service.customer(custId);
                if (c.isEmpty()) {
                    msg = "PRC404E CUSTOMER " + custId + " NOT FOUND - IMS STATUS GE";
                } else {
                    Map<String, Object> r = c.get();
                    detail.append("<p id=\"c-name\">").append(esc((String) r.get("name"))).append("</p>");
                    detail.append("<table id=\"acct-list\"><caption>ACCOUNTS (GNP ACCOUNT)</caption>")
                          .append("<tr><th scope=\"col\">ACCOUNT</th><th scope=\"col\">TYPE</th>")
                          .append("<th scope=\"col\">STATUS</th><th scope=\"col\">BALANCE</th></tr>");
                    @SuppressWarnings("unchecked")
                    List<Map<String, Object>> accts = (List<Map<String, Object>>) r.get("accounts");
                    for (Map<String, Object> a : accts) {
                        detail.append("<tr id=\"row-").append(a.get("acctId")).append("\"><td>").append(a.get("acctId"))
                              .append("</td><td>").append(a.get("type")).append("</td><td>").append(a.get("status"))
                              .append("</td><td>").append(money((BigDecimal) a.get("balance"))).append("</td></tr>");
                    }
                    detail.append("</table>");
                    msg = "PRC000I " + accts.size() + " ACCOUNT(S) FOUND";
                }
            }
        }
        String body = """
            <form method="get" action="/cust">
              <label for="cust">CUSTOMER NUMBER ===&gt;</label>
              <input id="cust" name="cust" maxlength="8" size="9" value="%s" autofocus autocomplete="off">
              <button id="enter" type="submit">ENTER</button>
              <button id="pf3" type="submit" name="pf" value="3">PF3=RETURN</button>
            </form>
            %s
            """.formatted(esc(custId), detail);
        html(ex, screen("PRCUS00", "CUSTOMER INQUIRY - IMS CUSTDB", user, body, msg, true));
    }

    private void jobs(HttpExchange ex, String user) throws IOException {
        Optional<Map<String, Object>> job = service.lastJob("PRACCTD");
        StringBuilder body = new StringBuilder();
        String msg;
        if (job.isEmpty()) {
            msg = "PRJ404W NO OUTPUT FOR JOB PRACCTD";
        } else {
            Map<String, Object> j = job.get();
            body.append("<p>JOB PRACCTD  MAXCC=<span id=\"j-maxcc\">")
                .append(String.format("%04d", ((Number) j.get("maxcc")).intValue())).append("</span></p>");
            body.append("<table id=\"step-list\"><caption>STEP CONDITION CODES</caption>")
                .append("<tr><th scope=\"col\">STEP</th><th scope=\"col\">RC</th></tr>");
            @SuppressWarnings("unchecked")
            Map<String, Object> steps = (Map<String, Object>) j.get("steps");
            for (Map.Entry<String, Object> s : steps.entrySet()) {
                body.append("<tr><td>").append(esc(s.getKey())).append("</td><td id=\"rc-")
                    .append(esc(s.getKey().replace('.', '-'))).append("\">").append(esc(String.valueOf(s.getValue())))
                    .append("</td></tr>");
            }
            body.append("</table>");
            msg = "PRJ000I JOB STATUS DISPLAYED";
        }
        body.append("<form method=\"get\" action=\"/jobs\"><button id=\"pf3\" type=\"submit\" name=\"pf\" value=\"3\">PF3=RETURN</button></form>");
        html(ex, screen("PRJOB00", "BATCH JOB STATUS", user, body.toString(), msg, true));
    }

    // ------------------------------------------------------------------ rendering

    private String signon(String userid, String msg) {
        String body = """
            <pre class="banner">
             ____   ___   ____  _____   ____    ___ __   __ _    _
            |  _ \\ / _ \\ |  _ \\|_   _| |  _ \\  / _ \\\\ \\ / // \\  | |
            | |_) | | | || |_) | | |   | |_) || | | |\\ V // _ \\ | |
            |  __/| |_| ||  _ <  | |   |  _ < | |_| | | |/ ___ \\| |___
            |_|    \\___/ |_| \\_\\ |_|   |_| \\_\\ \\___/  |_/_/   \\_\\_____|
            </pre>
            <p>AUTHORIZED USERS ONLY - QE LAB SYSTEM PRQ1</p>
            <form method="post" action="/signon">
              <div><label for="userid">USERID . . . .</label>
                   <input id="userid" name="userid" maxlength="8" size="9" value="%s" autofocus autocomplete="off"></div>
              <div><label for="password">PASSWORD . . .</label>
                   <input id="password" name="password" type="password" maxlength="8" size="9"></div>
              <button id="enter" type="submit">ENTER</button>
            </form>
            """.formatted(esc(userid));
        return screen("PRSGN00", "PORT ROYAL HOST SIGN-ON", "", body, msg, false);
    }

    private static String screen(String id, String title, String user, String body, String msg, boolean signedOn) {
        String level = msg.length() > 7 ? String.valueOf(msg.charAt(7)) : "I";
        return """
            <!DOCTYPE html>
            <html lang="en"><head><meta charset="utf-8">
            <title>%s - %s</title>
            <style>
              body{background:#000;color:#33ff66;font-family:"Courier New",monospace;margin:0}
              main{max-width:82ch;margin:1rem auto;border:1px solid #1f7a3a;padding:1rem;min-height:30rem}
              header{display:flex;justify-content:space-between;color:#7fdbff}
              h1{font-size:1rem;color:#ffffff;margin:.5rem 0 1rem}
              input{background:#000;color:#ffffff;border:0;border-bottom:1px solid #33ff66;font:inherit;text-transform:uppercase}
              input:focus{outline:2px solid #ffff66}
              button{background:#003311;color:#33ff66;border:1px solid #33ff66;font:inherit;margin:.25rem}
              button:focus{outline:2px solid #ffff66}
              dl.fields{display:grid;grid-template-columns:16ch 1fr}
              dd{margin:0;color:#ffffff} pre{margin:.1rem 0} table{border-collapse:collapse}
              td,th{padding:0 1.5ch;text-align:left}
              #msg{margin-top:1rem;min-height:1.2rem} .E{color:#ff6b6b} .W{color:#ffff66} .S{color:#ff6b6b}
              footer{margin-top:1rem;color:#7fdbff}
            </style></head>
            <body><main>
              <header><span id="screen-id">%s</span><span id="userid-display">%s</span><span>PRQ1</span></header>
              <h1>%s</h1>
              %s
              <div id="msg" role="status" aria-live="polite" class="%s">%s</div>
              <footer>%s</footer>
            </main>
            <script>
              document.addEventListener('keydown', function (e) {
                if (e.key === 'F3') { var b = document.getElementById('pf3'); if (b) { e.preventDefault(); b.click(); } }
              });
            </script>
            </body></html>
            """.formatted(id, esc(title), id, esc(user), esc(title), body, level, esc(msg),
                signedOn ? "ENTER=PROCESS  F3=RETURN" : "ENTER=SIGN ON");
    }

    private static String money(BigDecimal v) {
        return String.format("%,.2f", v);
    }

    static String esc(String s) {
        if (s == null) {
            return "";
        }
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;").replace("'", "&#39;");
    }

    // ------------------------------------------------------------------ http helpers

    private Optional<String> sessionId(HttpExchange ex) {
        List<String> cookies = ex.getRequestHeaders().getOrDefault("Cookie", List.of());
        for (String header : cookies) {
            for (String c : header.split(";")) {
                String[] kv = c.trim().split("=", 2);
                if (kv.length == 2 && kv[0].equals(COOKIE)) {
                    return Optional.of(kv[1]);
                }
            }
        }
        return Optional.empty();
    }

    private String currentUser(HttpExchange ex) {
        return sessionId(ex).map(sessions::get).orElse(null);
    }

    private static Map<String, String> params(HttpExchange ex) throws IOException {
        Map<String, String> out = new LinkedHashMap<>();
        String query = ex.getRequestURI().getRawQuery();
        parse(query, out);
        if ("POST".equals(ex.getRequestMethod())) {
            parse(new String(ex.getRequestBody().readNBytes(8192), StandardCharsets.UTF_8), out);
        }
        return out;
    }

    private static void parse(String s, Map<String, String> out) {
        if (s == null || s.isEmpty()) {
            return;
        }
        for (String pair : s.split("&")) {
            String[] kv = pair.split("=", 2);
            out.put(URLDecoder.decode(kv[0], StandardCharsets.UTF_8),
                    kv.length > 1 ? URLDecoder.decode(kv[1], StandardCharsets.UTF_8) : "");
        }
    }

    private static void redirect(HttpExchange ex, String to) throws IOException {
        ex.getResponseHeaders().set("Location", to);
        ex.sendResponseHeaders(303, -1);
    }

    private static void html(HttpExchange ex, String page) throws IOException {
        byte[] b = page.getBytes(StandardCharsets.UTF_8);
        ex.getResponseHeaders().set("Content-Type", "text/html; charset=utf-8");
        ex.getResponseHeaders().set("X-Content-Type-Options", "nosniff");
        ex.getResponseHeaders().set("X-Frame-Options", "DENY");
        ex.getResponseHeaders().set("Cache-Control", "no-store");
        ex.sendResponseHeaders(200, b.length);
        try (OutputStream os = ex.getResponseBody()) {
            os.write(b);
        }
    }

    /** Used by tests to confirm the protected screens. */
    public static Set<String> protectedScreens() {
        return Set.of("/menu", "/acct", "/cust", "/jobs");
    }
}
