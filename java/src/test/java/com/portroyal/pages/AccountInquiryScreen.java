package com.portroyal.pages;

import org.openqa.selenium.By;
import org.openqa.selenium.WebDriver;

/** PRACT00 - account inquiry. Field ids: f-acct-name f-cust-id f-type f-status f-balance f-od-limit f-available f-last-txn */
public class AccountInquiryScreen extends HostScreen {
    public AccountInquiryScreen(WebDriver driver) {
        super(driver);
    }

    public void inquire(String acctId) {
        type("acct", acctId);
        enter();
    }

    public String field(String name) {
        return driver.findElement(By.id("f-" + name)).getText();
    }
}
