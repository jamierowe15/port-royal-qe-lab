package com.portroyal.support;

import com.github.tomakehurst.wiremock.WireMockServer;
import com.portroyal.api.AccountApiServer;
import com.portroyal.api.AccountService;
import com.portroyal.host.GreenScreenServer;
import com.portroyal.tdm.TestDataGenerator;

import java.io.IOException;

import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.options;

/**
 * Starts the systems under test once per test run, on free ports:
 * the Account API, the PRTN3270 green screen and a WireMock virtual
 * credit bureau that stands in for the third-party dependency.
 */
public final class LabEnvironment {
    private static WireMockServer bureau;
    private static AccountService service;
    private static AccountApiServer api;
    private static GreenScreenServer host;

    private LabEnvironment() {
    }

    public static synchronized void start() throws IOException {
        if (api != null) {
            return;
        }
        bureau = new WireMockServer(options().dynamicPort());
        bureau.start();
        service = new AccountService(TestDataGenerator.HLQ);
        api = new AccountApiServer(service, "http://localhost:" + bureau.port()).start(0);
        host = new GreenScreenServer(service).start(0);
    }

    public static synchronized void stop() {
        if (api != null) {
            api.stop();
            host.stop();
            bureau.stop();
            api = null;
        }
    }

    public static String apiBase() { return "http://localhost:" + api.port(); }
    public static String hostBase() { return "http://localhost:" + host.port(); }
    public static WireMockServer bureau() { return bureau; }
    public static AccountService service() { return service; }
}
