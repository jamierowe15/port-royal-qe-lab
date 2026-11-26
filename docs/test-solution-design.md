# End-to-end test solution design

## Architecture of the test solution
```
                 ┌────────────── Cucumber (JUnit Platform suite) ──────────────┐
 features/*.feature ─▶ step glue (picocontainer ScenarioContext)                │
                 │   BatchSteps ─▶ jclrun.py ─▶ GnuCOBOL ACCTUPD               │
                 │   FileAidSteps / OracleSteps ─▶ File-AID lite + PostingOracle│
                 │   Db2Steps ─▶ JDBC (H2 MODE=DB2 | IBM Db2 via -Pdb2)        │
                 │   ImsSteps ─▶ DL/I simulator (GU/GN/GNP/ISRT/REPL/DLET)     │
                 │   ApiSteps ─▶ REST Assured ─▶ Account API ─▶ WireMock bureau │
                 │   HostSteps ─▶ Selenium page objects ─▶ PRTN3270 + axe-core │
                 │   NfrSteps ─▶ Java HttpClient load, timing, cookies          │
                 └──────────▶ cucumber.json ─▶ rtm.py ─▶ RTM / quality report / checklist
```

## Design decisions
- **Requirement ids are tags.** `@BR-04`, `@S3-JCL` - the RTM is generated, never hand-maintained.
- **Independent oracle.** `PostingOracle` re-implements the rules in Java so generated data
  (500 accounts / 2,000 transactions) can be checked field by field - a test does not trust the program it tests.
- **Baseline compare for release candidates.** Production release output is the oracle for the candidate;
  any difference is either an intended change or a defect.
- **Page objects for host screens.** One class per screen id; tests never use raw locators.
- **Virtualize what you do not own.** The credit bureau is WireMock; every failure mode is a stub.
- **Fresh state per scenario.** TDM provisioning in every Background; servers re-read the datasets.

## Early automation opportunities found
1. File-AID validate as a pre-batch gate (S0C7 hunt) - cheap and catches bad feeds before the job abends.
2. Baseline compare for every COBOL change - one scenario protects every business rule at once.
3. Job-status screen check after batch - replaces a manual morning "did it run" check.
4. Accessibility scans on every screen journey - zero extra test steps.
