@mainframe @defect @R04 @S8
Feature: Release 2.1 candidate regression against the production baseline
  As a QE engineer in the release train
  I want the release candidate compared with production output on the same data
  So that regressions are found and logged before the change is approved

  Scenario: The 2.1 refactor of the funds check is caught and logged as a defect
    Given the "smoke" test data profile is provisioned
    And production release 2.0 has produced a baseline master
    When release 2.1 runs against the same data
    And File-AID compares PRQE.TEST.ACCT.MASTER.BASELINE with PRQE.TEST.ACCT.MASTER.NEW on ACCT-ID
    Then the compare shows exactly these changed accounts:
      | A000000001 |
      | A000000005 |
      | A000000007 |
    And every difference is a withdrawal equal to the available funds rejected with R004
    And a defect is logged in Jira import format for release 2.1 with severity HIGH
