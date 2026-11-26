@host @ui @S4
Feature: PRTN3270 green-screen host automation with Selenium
  As a QE engineer
  I want the host screens driven by Selenium like a teller would use them
  So that host regressions are caught without manual keying

  Background:
    Given the daily batch has run on the "smoke" data set
    And I am on the PRTN3270 sign-on screen

  @negative
  Scenario: Invalid sign-on is refused
    When I sign on as QEUSER1 with password WRONGPW
    Then the screen PRSGN00 is displayed
    And the message line shows "PRS001E INVALID USERID OR PASSWORD"

  @smoke
  Scenario: Teller looks up an account after the batch
    When I sign on as qeuser1 with password PORT2026
    Then the screen PRMNU00 is displayed
    And the signed-on user is QEUSER1
    When I select menu option 1
    And I inquire on account A000000007
    Then the screen PRACT00 is displayed
    And the account field balance shows "-200.00"
    And the account field available shows "0.00"
    And the account field status shows "ACTIVE"
    And the message line shows "PRA000I ACCOUNT DISPLAYED"

  @negative
  Scenario Outline: Account inquiry error messages
    When I sign on as QEUSER1 with password PORT2026
    And I select menu option 1
    And I inquire on account <account>
    Then the message line shows "<message>"

    Examples:
      | account    | message                                      |
      | A999999999 | PRA404E ACCOUNT A999999999 NOT FOUND         |
      | B12        | PRA400E ACCOUNT NUMBER MUST BE 'A' + 9 DIGITS |

  Scenario: PF3 returns to the menu and signs off from the menu
    When I sign on as QEUSER1 with password PORT2026
    And I select menu option 1
    And I press F3
    Then the screen PRMNU00 is displayed
    When I press F3
    Then the screen PRSGN00 is displayed
    And the message line shows "PRS010I YOU ARE SIGNED OFF"

  @S3-IMS
  Scenario: Customer inquiry lists the accounts held in IMS
    When I sign on as QEUSER1 with password PORT2026
    And I select menu option 2
    And I inquire on customer C0000001
    Then the customer account list shows:
      | A000000001 |
      | A000000002 |

  @S3-JCL
  Scenario: Job status screen shows the batch condition codes
    When I sign on as QEUSER1 with password PORT2026
    And I select menu option 3
    Then the job status shows MAXCC "0004" and step "STEP020.UPDATE" RC "4"

  @security @negative
  Scenario: Screens cannot be reached without signing on
    When I open "/acct" without signing on
    Then the screen PRSGN00 is displayed
    And the message line shows "PRS003E SESSION EXPIRED - PLEASE SIGN ON"

  @accessibility @nfr @R10
  Scenario Outline: Host screens have no serious or critical accessibility violations
    When I sign on as QEUSER1 with password PORT2026
    And I open "<screen>"
    Then the page has no serious or critical accessibility violations

    Examples:
      | screen               |
      | /menu                |
      | /acct?acct=A000000001 |
      | /cust?cust=C0000001  |
      | /jobs                |
