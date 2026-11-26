package com.portroyal.steps;

import com.portroyal.support.Batch;
import com.portroyal.support.LabEnvironment;
import com.portroyal.support.ScenarioContext;
import io.cucumber.java.After;
import io.cucumber.java.AfterAll;
import io.cucumber.java.Before;
import io.cucumber.java.BeforeAll;
import io.cucumber.java.Scenario;
import io.restassured.RestAssured;
import org.openqa.selenium.OutputType;
import org.openqa.selenium.TakesScreenshot;

import java.sql.SQLException;

public class Hooks {
    private final ScenarioContext ctx;

    public Hooks(ScenarioContext ctx) {
        this.ctx = ctx;
    }

    @BeforeAll
    public static void startLab() throws Exception {
        Batch.ensureCompiled();
        LabEnvironment.start();
        RestAssured.enableLoggingOfRequestAndResponseIfValidationFails();
    }

    @AfterAll
    public static void stopLab() {
        LabEnvironment.stop();
    }

    @Before
    public void remember(Scenario scenario) {
        ctx.scenario = scenario;
    }

    @Before("@virtualization")
    public void resetVirtualServices() {
        LabEnvironment.bureau().resetAll();
    }

    @After
    public void cleanUp(Scenario scenario) {
        if (ctx.driver != null) {
            if (scenario.isFailed()) {
                byte[] png = ((TakesScreenshot) ctx.driver).getScreenshotAs(OutputType.BYTES);
                scenario.attach(png, "image/png", "screen at failure");
            }
            ctx.driver.quit();
        }
        if (ctx.db2 != null) {
            try {
                ctx.db2.close();
            } catch (SQLException ignored) {
                // connection already gone
            }
        }
        if (ctx.job != null && scenario.isFailed()) {
            scenario.attach(ctx.job.jesLog(), "text/plain", "JES job log " + ctx.job.jobname());
        }
    }
}
