package com.portroyal.pages;

import org.openqa.selenium.By;
import org.openqa.selenium.Keys;
import org.openqa.selenium.WebDriver;
import org.openqa.selenium.WebElement;
import org.openqa.selenium.support.ui.ExpectedConditions;
import org.openqa.selenium.support.ui.WebDriverWait;

import java.time.Duration;

/** Base page object for every PRTN3270 screen: screen id, message line, ENTER and PF3. */
public abstract class HostScreen {
    protected final WebDriver driver;
    protected final WebDriverWait wait;

    protected HostScreen(WebDriver driver) {
        this.driver = driver;
        this.wait = new WebDriverWait(driver, Duration.ofSeconds(10));
    }

    public String screenId() {
        return wait.until(ExpectedConditions.visibilityOfElementLocated(By.id("screen-id"))).getText();
    }

    public String message() {
        return driver.findElement(By.id("msg")).getText();
    }

    public String signedOnUser() {
        return driver.findElement(By.id("userid-display")).getText();
    }

    protected void type(String id, String text) {
        WebElement e = wait.until(ExpectedConditions.elementToBeClickable(By.id(id)));
        e.clear();
        e.sendKeys(text);
    }

    /** ENTER: a full send/receive round trip, so wait until the old screen is replaced. */
    public void enter() {
        WebElement page = driver.findElement(By.tagName("html"));
        driver.findElement(By.id("enter")).click();
        wait.until(ExpectedConditions.stalenessOf(page));
    }

    /** Press the F3 key like a 3270 user (the page maps it to the PF3 button). */
    public void pressF3() {
        WebElement page = driver.findElement(By.tagName("html"));
        driver.switchTo().activeElement().sendKeys(Keys.F3);
        wait.until(ExpectedConditions.stalenessOf(page));
    }

    public void waitForScreen(String id) {
        wait.until(ExpectedConditions.textToBe(By.id("screen-id"), id));
    }
}
