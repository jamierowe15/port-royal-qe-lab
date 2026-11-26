package com.portroyal.pages;

import org.openqa.selenium.WebDriver;

/** PRMNU00 - main menu. */
public class MenuScreen extends HostScreen {
    public MenuScreen(WebDriver driver) {
        super(driver);
    }

    public void select(String option) {
        type("option", option);
        enter();
    }
}
