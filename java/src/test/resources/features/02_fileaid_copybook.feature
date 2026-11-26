@mainframe @fileaid @S3-FILEAID @S3-COPYBOOK
Feature: Copybook-driven dataset checks with File-AID lite
  As a mainframe tester
  I want to browse, edit, validate and compare datasets through their copybooks
  So that I can set up test data and prove batch output without reading raw bytes

  Background:
    Given the "smoke" test data profile is provisioned

  @R03
  Scenario: The ACCTREC copybook maps to a 100-byte record
    Then copybook ACCTREC has record length 100
    And copybook ACCTREC has these fields:
      | field              | start | length | picture       |
      | ACCT-ID            | 1     | 10     | X(10)         |
      | ACCT-STATUS        | 22    | 1      | X(1)          |
      | ACCT-BAL           | 53    | 12     | S9(9)V9(2) TS |
      | ACCT-OD-LIMIT      | 65    | 9      | 9(7)V9(2)     |
      | ACCT-LAST-TXN-DATE | 74    | 8      | X(8)          |

  @BR-07
  Scenario: Validate finds the record that would S0C7 on the mainframe
    Then File-AID validate of PRQE.TEST.TRAN.DAILY with copybook TRANREC reports 1 invalid record
    And the invalid record report mentions "TRN-AMT ('0000ABC00')"

  @R02 @BR-03
  Scenario: Test data set up with File-AID edit drives the expected result
    When File-AID edit sets ACCT-STATUS to "F" for account A000000005 in PRQE.TEST.ACCT.MASTER
    And the daily posting job PRACCTD runs
    Then transaction A000000005 sequence 2 is rejected with reason R003
    And account A000000005 has balance 100.00 and status F

  @R04
  Scenario: Compare old and new masters to prove exactly which accounts changed
    When the daily posting job PRACCTD runs
    And File-AID compares PRQE.TEST.ACCT.MASTER with PRQE.TEST.ACCT.MASTER.NEW on ACCT-ID
    Then the compare shows exactly these changed accounts:
      | A000000001 |
      | A000000005 |
      | A000000006 |
      | A000000007 |
    And the compare shows no inserted or deleted records
    And the compare shows ACCT-STATUS changed from "A" to "C" for account A000000006
    And the compare shows ACCT-BAL changed from "1500.00" to "-505.00" for account A000000001

  @S3-COPYBOOK
  Scenario: Selecting records by copybook field
    When the daily posting job PRACCTD runs
    Then File-AID select on PRQE.TEST.ACCT.MASTER.NEW where ACCT-STATUS is "C" returns:
      | A000000003 |
      | A000000006 |
