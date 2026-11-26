package com.portroyal.pages;

import org.openqa.selenium.By;
import org.openqa.selenium.WebDriver;
import org.openqa.selenium.WebElement;

import java.util.List;

/** PRCUS00 - customer inquiry backed by IMS CUSTDB. */
public class CustomerInquiryScreen extends HostScreen {
    public CustomerInquiryScreen(WebDriver driver) {
        super(driver);
    }

    public void inquire(String custId) {
        type("cust", custId);
        enter();
    }

    public List<String> accountIds() {
        List<WebElement> rows = driver.findElements(By.cssSelector("#acct-list tr[id^='row-']"));
        return rows.stream().map(r -> r.getAttribute("id").substring(4)).toList();
    }
}
