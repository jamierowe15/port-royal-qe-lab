@db2 @S3-DB2
Feature: DB2 load and data integrity
  As a QE engineer
  I want the DB2 tables checked against the batch datasets after the LOAD step
  So that online channels read the same numbers the batch produced

  Background:
    Given the daily batch has run on the "smoke" data set
    And the DB2 LOAD step has run

  Scenario: Row counts reconcile with the batch outputs
    Then table PRQE.ACCOUNT has 8 rows
    And table PRQE.TXN_HISTORY has 6 rows

  @BR-09
  Scenario: Balances reconcile between DB2 and the new master
    Then the sum of BALANCE in PRQE.ACCOUNT equals the sum of ACCT-BAL in PRQE.TEST.ACCT.MASTER.NEW
    And the SQL "SELECT ACCT_ID FROM PRQE.ACCOUNT WHERE STATUS = 'C' ORDER BY ACCT_ID" returns:
      | A000000003 |
      | A000000006 |
    And TXN_HISTORY for account A000000001 has 3 rows and the last NEW_BALANCE is -505.00

  @negative
  Scenario: Referential integrity rejects a transaction for an unknown account
    When a TXN_HISTORY row is inserted for account A999999999
    Then DB2 rejects it with an SQLSTATE starting "23"

  @negative
  Scenario: The check constraint rejects an invalid account status
    When account A000000001 is updated to status "X"
    Then DB2 rejects it with an SQLSTATE starting "23"
