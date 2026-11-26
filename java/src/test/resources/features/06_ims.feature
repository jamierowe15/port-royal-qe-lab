@ims @S3-IMS
Feature: IMS CUSTDB DL/I calls and status codes
  As a QE engineer
  I want to exercise the DL/I calls the online and batch programs make
  So that I can prove hierarchy navigation and status codes

  Background:
    Given the daily batch has run on the "smoke" data set
    And the IMS CUSTDB is loaded from the batch outputs

  Scenario: GU on a qualified root returns the customer with a blank status
    When I issue GU with SSA "CUSTOMER(CUSTID =C0000001)"
    Then the PCB status code is "  "
    And the segment returned is CUSTOMER with key C0000001
    And the PCB key feedback is "C0000001"

  Scenario: GNP walks only the accounts under the current customer, then GE
    When I issue GU with SSA "CUSTOMER(CUSTID =C0000001)"
    And I issue GNP with SSA "ACCOUNT" until the status is not blank
    Then the keys returned are:
      | A000000001 |
      | A000000002 |
    And the PCB status code is "GE"

  Scenario: A path call down to a transaction segment
    When I issue GU with SSAs "CUSTOMER(CUSTID =C0000001)", "ACCOUNT(ACCTID =A000000001)", "TXN(TXNSEQ =000002)"
    Then the PCB status code is "  "
    And the segment field CODE is "WD"
    And the PCB key feedback is "C0000001A000000001000002"

  @negative
  Scenario: GU for a customer that does not exist returns GE
    When I issue GU with SSA "CUSTOMER(CUSTID =C9999999)"
    Then the PCB status code is "GE"

  Scenario: Reading the whole database sequentially ends with GB
    When I read the whole database with unqualified GN calls
    Then 21 segments were returned before status "GB"

  @negative
  Scenario: Inserting a duplicate root returns II
    When I insert a CUSTOMER segment with CUSTID C0000001
    Then the PCB status code is "II"

  @negative
  Scenario: REPL without a get-hold returns DJ and changing the key returns DA
    When I issue GU with SSA "ACCOUNT(ACCTID =A000000002)"
    And I replace field STATUS with "F"
    Then the PCB status code is "DJ"
    When I issue GHU with SSA "ACCOUNT(ACCTID =A000000002)"
    And I replace field ACCTID with "A000000099"
    Then the PCB status code is "DA"

  Scenario: GHU, REPL and DLET maintain the hierarchy
    When I issue GHU with SSA "ACCOUNT(ACCTID =A000000002)"
    And I replace field STATUS with "F"
    Then the PCB status code is "  "
    When I issue GU with SSA "ACCOUNT(ACCTID =A000000002)"
    Then the segment field STATUS is "F"
    When I issue GHU with SSA "ACCOUNT(ACCTID =A000000001)"
    And I delete the held segment
    Then the database has 0 TXN segments under account A000000001
    And the database has 7 ACCOUNT segments
