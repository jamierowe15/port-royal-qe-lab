@mainframe @regression @tdm @R08
Feature: Generated-data regression against an independent test oracle
  As a QE engineer
  I want hundreds of generated accounts posted and checked against a Java oracle
  So that the business rules hold beyond the hand-built seed records

  Scenario: 500 generated accounts and 2,000 transactions match the oracle field for field
    Given the "regression" test data profile is provisioned
    When the daily posting job PRACCTD runs
    Then the job ends with MAXCC 4
    And the new master matches the oracle's expected master field for field
    And the rejects match the oracle's expected reject reasons
    And the control report counts match the oracle

  @R02
  Scenario: Generated test data carries no real customer names
    Given the "regression" test data profile is provisioned
    Then every generated account name comes from the masking dictionary
