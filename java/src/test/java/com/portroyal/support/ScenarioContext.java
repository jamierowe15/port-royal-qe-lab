package com.portroyal.support;

import com.portroyal.ims.DliDatabase;
import com.portroyal.ims.Pcb;
import com.portroyal.ims.Segment;
import io.cucumber.java.Scenario;
import io.restassured.response.Response;
import io.restassured.specification.RequestSpecification;
import org.openqa.selenium.WebDriver;

import java.sql.Connection;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

/** Per-scenario state shared between step classes (injected by cucumber-picocontainer). */
public class ScenarioContext {
    public Scenario scenario;
    public Batch.JobResult job;

    // API
    public RequestSpecification request;
    public Response response;

    // host UI
    public WebDriver driver;

    // IMS
    public DliDatabase ims;
    public Pcb pcb;
    public Optional<Segment> segment = Optional.empty();

    // DB2
    public Connection db2;
    public Exception lastSqlError;

    public final Map<String, Object> scratch = new HashMap<>();
}
