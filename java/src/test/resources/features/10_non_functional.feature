@nfr @R10
Feature: Non-functional checks - performance, operational readiness and security
  As the release owner
  I want performance, readiness and security checked in every pipeline run
  So that a functionally correct build is also safe to promote

  @performance
  Scenario: Batch volume run - 20,000 accounts and 100,000 transactions
    Given the "volume" test data profile is provisioned
    When the daily posting job PRACCTD runs
    Then the job ends with MAXCC 4
    And the job finished within 60 seconds
    And the control report shows 100000 transactions read in total

  @performance
  Scenario: API latency under concurrent load
    Given the daily batch has run on the "smoke" data set
    When 10 concurrent clients each send 30 account inquiries
    Then no request failed
    And the 95th percentile response time is under 500 ms

  @readiness
  Scenario: Operational readiness - health check and fresh data after the batch
    Given the daily batch has run on the "smoke" data set
    When I GET "/api/v1/health"
    Then the response status is 200
    And the response field "status" is "UP"
    And the response time is under 1000 ms
    Given I am authenticated as a teller
    When I GET "/api/v1/accounts/A000000006"
    Then the response field "statusText" is "CLOSED"

  @security @negative
  Scenario Outline: Protected endpoints refuse missing, invalid and under-privileged tokens
    Given the daily batch has run on the "smoke" data set
    And I am authenticated as <who>
    When I send <method> to "<path>"
    Then the response status is <status>
    And the response body does not contain "Exception"

    Examples:
      | who          | method | path                               | status |
      | nobody       | GET    | /api/v1/accounts/A000000001        | 401    |
      | a forged token | GET  | /api/v1/accounts/A000000001        | 401    |
      | nobody       | GET    | /api/v1/customers/C0000001         | 401    |
      | a read-only user | POST | /api/v1/accounts/A000000001/holds | 403    |
      | a teller     | DELETE | /api/v1/accounts/A000000001        | 405    |

  @security
  Scenario: Security headers and correlation id on every API response
    Given the daily batch has run on the "smoke" data set
    And I am authenticated as a teller
    And the request carries correlation id "PRQE-TEST-0001"
    When I GET "/api/v1/accounts/A000000001"
    Then the response header "X-Correlation-ID" is "PRQE-TEST-0001"
    And the response header "X-Content-Type-Options" is "nosniff"
    And the response header "Cache-Control" is "no-store"

  @security @negative
  Scenario: Malformed and wrongly typed request bodies are rejected
    Given the daily batch has run on the "smoke" data set
    And I am authenticated as a teller
    When I POST "/api/v1/accounts/A000000002/holds" with JSON:
      """
      {"amount": 10,
      """
    Then the response status is 400
    And the error code is JSON400
    When I POST "/api/v1/accounts/A000000002/holds" as "text/plain" with body "amount=10"
    Then the response status is 415

  @security
  Scenario: The host session cookie is HttpOnly and SameSite
    When a user signs on to PRTN3270 over HTTP
    Then the session cookie has the HttpOnly and SameSite=Strict attributes
