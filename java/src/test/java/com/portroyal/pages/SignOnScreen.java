package com.portroyal.pages;

import org.openqa.selenium.WebDriver;

/** PRSGN00 - sign-on. */
public class SignOnScreen extends HostScreen {
    public SignOnScreen(WebDriver driver) {
        super(driver);
    }

    public SignOnScreen open(String baseUrl) {
        driver.get(baseUrl + "/");
        waitForScreen("PRSGN00");
        return this;
    }

    public void signOn(String userid, String password) {
        type("userid", userid);
        type("password", password);
        enter();
    }
}
