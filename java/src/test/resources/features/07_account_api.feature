@api @S6
Feature: Port Royal Account API
  As a digital channel
  I want a REST API over the host account data
  So that the mobile app shows the balances the batch produced

  Background:
    Given the daily batch has run on the "smoke" data set

  @smoke @R05
  Scenario: Read an account after the nightly batch
    Given I am authenticated as a teller
    When I GET "/api/v1/accounts/A000000001"
    Then the response status is 200
    And the response matches the "account" JSON schema
    And the response field "balance" equals -505.00
    And the response field "available" equals -5.00
    And the response field "statusText" is "ACTIVE"
    And the response field "lastTxnDate" is "2026-11-26"

  Scenario: A customer and their accounts come from IMS
    Given I am authenticated as a teller
    When I GET "/api/v1/customers/C0000001"
    Then the response status is 200
    And the response matches the "customer" JSON schema
    And the response list "accounts.acctId" is:
      | A000000001 |
      | A000000002 |
    And the response field "imsStatus" is "GE"

  @negative
  Scenario Outline: Input validation and not-found handling
    Given I am authenticated as a teller
    When I GET "<path>"
    Then the response status is <status>
    And the error code is <code>
    And the response matches the "error" JSON schema

    Examples:
      | path                                  | status | code     |
      | /api/v1/accounts/A999999999           | 404    | ACCT404  |
      | /api/v1/accounts/12345                | 400    | ACCT400  |
      | /api/v1/accounts/A00000000%27%20OR%201=1 | 400 | ACCT400  |
      | /api/v1/customers/C9999999            | 404    | CUST404  |
      | /api/v1/customers/X1                  | 400    | CUST400  |
      | /api/v1/nothing-here                  | 404    | NOTFOUND |

  @BR-04
  Scenario Outline: Hold boundary values follow BR-04 (equal to available is allowed)
    Given I am authenticated as a teller
    When I POST "/api/v1/accounts/<account>/holds" with JSON:
      """
      {"amount": <amount>}
      """
    Then the response status is <status>

    Examples:
      | account    | amount   | status | note                     |
      | A000000002 | 10000.00 | 201    | equal to available       |
      | A000000008 | 75.26    | 422    | one cent over available  |
      | A000000008 | 75.25    | 201    | exactly available        |
      | A000000002 | 0        | 400    | zero amount              |
      | A000000002 | -5.00    | 400    | negative amount          |
      | A000000002 | 1.005    | 400    | three decimals           |
      | A000000004 | 1.00     | 409    | frozen account           |

  @BR-04
  Scenario: Holds reduce the available balance
    Given I am authenticated as a teller
    When I POST "/api/v1/accounts/A000000008/holds" with JSON:
      """
      {"amount": 75.25}
      """
    Then the response status is 201
    And the response field "availableAfter" equals 0.00
    And the response field "holdId" matches "H[0-9]{6}"
    When I POST "/api/v1/accounts/A000000008/holds" with JSON:
      """
      {"amount": 0.01}
      """
    Then the response status is 422
    And the error code is HOLD422
    When I GET "/api/v1/accounts/A000000008"
    Then the response field "held" equals 75.25
    And the response field "available" equals 0.00
