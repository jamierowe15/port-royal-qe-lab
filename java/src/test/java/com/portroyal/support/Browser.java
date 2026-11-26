package com.portroyal.support;

import org.openqa.selenium.WebDriver;
import org.openqa.selenium.chrome.ChromeDriver;
import org.openqa.selenium.chrome.ChromeOptions;

/** Chrome WebDriver factory. Selenium Manager downloads a matching chromedriver automatically. */
public final class Browser {
    private Browser() {
    }

    public static WebDriver chrome() {
        ChromeOptions o = new ChromeOptions();
        if (Boolean.parseBoolean(System.getProperty("headless", "true"))) {
            o.addArguments("--headless=new");
        }
        o.addArguments("--no-sandbox", "--disable-dev-shm-usage", "--window-size=1280,900", "--no-proxy-server");
        return new ChromeDriver(o);
    }
}
