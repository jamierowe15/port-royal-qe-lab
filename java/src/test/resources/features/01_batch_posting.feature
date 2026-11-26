@mainframe @batch @S3-JCL @S3-PROC
Feature: PRACCTD daily posting cycle (JCL, PROC and COBOL batch)
  As the deposits operations team
  I want the nightly posting job to apply every valid transaction and reject the rest
  So that account balances are correct when branches open

  Background:
    Given the "smoke" test data profile is provisioned

  @smoke @R01
  Scenario: The job runs end to end with the expected condition codes
    When the daily posting job PRACCTD runs
    Then the job ends with MAXCC 4
    And step "STEP005" ends with condition code 0
    And step "STEP010" ends with condition code 0
    And step "STEP020.UPDATE" ends with condition code 4
    And step "STEP030" ends with condition code 0
    And step "STEP040" ends with condition code 0
    And the job log contains "IEFC001I PROCEDURE ACCTPROC WAS EXPANDED"

  @BR-01 @BR-02 @BR-03 @BR-04 @BR-05 @BR-08
  Scenario Outline: Posting rules update the account master
    When the daily posting job PRACCTD runs
    Then account <account> has balance <balance> and status <status>
    And account <account> has last transaction date "<lastTxn>"

    Examples:
      | account    | balance  | status | lastTxn  | why                                        |
      | A000000001 | -505.00  | A      | 20261126 | deposit, exact-boundary withdrawal, fee    |
      | A000000002 | 10000.00 | A      | 20261120 | withdrawal one cent over available refused |
      | A000000003 | 0.00     | C      | 20261120 | closed account untouched                   |
      | A000000004 | 250.00   | F      | 20261120 | frozen account untouched                   |
      | A000000005 | 0.00     | A      | 20261126 | withdrawal equal to the balance allowed    |
      | A000000006 | 0.00     | C      | 20261126 | zero-balance account closed                |
      | A000000007 | -200.00  | A      | 20261126 | overdrawn account uses remaining overdraft |

  @BR-01 @BR-02 @BR-03 @BR-04 @BR-05 @BR-06 @BR-07
  Scenario Outline: Invalid transactions are rejected with the right reason code
    When the daily posting job PRACCTD runs
    Then transaction <account> sequence <seq> is rejected with reason <reason>

    Examples:
      | account    | seq | reason |
      | A000000009 | 1   | R001   |
      | A000000003 | 1   | R002   |
      | A000000004 | 1   | R003   |
      | A000000002 | 1   | R004   |
      | A000000008 | 3   | R005   |
      | A000000008 | 1   | R006   |
      | A000000008 | 2   | R007   |

  @BR-09
  Scenario: The control report balances to the posted transaction log
    When the daily posting job PRACCTD runs
    Then the control report shows 13 transactions read, 6 posted and 7 rejected
    And the control report totals reconcile with the posted transaction log
    And the rejects backup dataset holds the same records as the rejects dataset

  @BR-10
  Scenario: STEP040 is bypassed by COND when there are no rejects
    Given the daily transaction file contains only:
      | account    | seq | code | amount |
      | A000000001 | 1   | DP   | 10.00  |
      | A000000002 | 1   | DP   | 20.00  |
    When the daily posting job PRACCTD runs
    Then the job ends with MAXCC 0
    And step "STEP040" is bypassed by COND

  @negative
  Scenario: A missing input dataset is a JCL error and nothing is posted
    Given the dataset "PRQE.TEST.ACCT.MASTER" is deleted
    When the daily posting job PRACCTD runs
    Then the job ends with MAXCC 16
    And the job log contains "IEF212I"
    And the job log contains "DATA SET NOT FOUND PRQE.TEST.ACCT.MASTER"

  @negative @BR-11
  Scenario: Transactions out of sequence stop the program with RC 12
    Given the daily posting job uses an unsorted transaction file without the SORT step
    When the daily posting job PRACCTD runs
    Then step "STEP020.UPDATE" ends with condition code 12
    And step "STEP030" is bypassed by COND
    And the job log contains "PROCEDURE ACCTPROC WAS EXPANDED"
