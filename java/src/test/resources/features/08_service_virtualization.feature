@api @virtualization @R07
Feature: Credit summary with a virtualized credit bureau
  As a QE engineer
  I want the third-party credit bureau replaced by a WireMock virtual service
  So that I can test every bureau behaviour, including failures, on demand

  Background:
    Given the daily batch has run on the "smoke" data set
    And I am authenticated as a teller

  Scenario Outline: Bureau score maps to a risk tier
    Given the virtual credit bureau returns score <score> for customer C0000001
    When I GET "/api/v1/customers/C0000001/credit-summary"
    Then the response status is 200
    And the response field "riskTier" is "<tier>"
    And the virtual credit bureau received 1 request for customer C0000001 with API key "lab-bureau-key"

    Examples:
      | score | tier   |
      | 800   | LOW    |
      | 720   | LOW    |
      | 719   | MEDIUM |
      | 620   | MEDIUM |
      | 619   | HIGH   |

  @negative
  Scenario: Bureau outage gives a clean 503
    Given the virtual credit bureau fails with HTTP 500 for customer C0000001
    When I GET "/api/v1/customers/C0000001/credit-summary"
    Then the response status is 503
    And the error code is DEP503

  @negative
  Scenario: A slow bureau is timed out after 2 seconds
    Given the virtual credit bureau answers after 3000 ms for customer C0000001
    When I GET "/api/v1/customers/C0000001/credit-summary"
    Then the response status is 503
    And the error code is DEP503

  @negative
  Scenario: A garbled bureau response is reported as a bad gateway
    Given the virtual credit bureau returns malformed JSON for customer C0000001
    When I GET "/api/v1/customers/C0000001/credit-summary"
    Then the response status is 502
    And the error code is DEP502

  @negative
  Scenario: No bureau file for the customer
    Given the virtual credit bureau has no file for customer C0000001
    When I GET "/api/v1/customers/C0000001/credit-summary"
    Then the response status is 404
    And the error code is BUREAU404
