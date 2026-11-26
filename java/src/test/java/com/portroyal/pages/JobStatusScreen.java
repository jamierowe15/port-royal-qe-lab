package com.portroyal.pages;

import org.openqa.selenium.By;
import org.openqa.selenium.WebDriver;

/** PRJOB00 - batch job status. */
public class JobStatusScreen extends HostScreen {
    public JobStatusScreen(WebDriver driver) {
        super(driver);
    }

    public String maxcc() {
        return driver.findElement(By.id("j-maxcc")).getText();
    }

    public String stepRc(String step) {
        return driver.findElement(By.id("rc-" + step.replace('.', '-'))).getText();
    }
}
