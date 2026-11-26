# Test plan - Port Royal Deposits release 2.1

## 1. Scope
In scope: PRACCTD batch (JCL, PROC ACCTPROC, COBOL ACCTUPD), datasets/copybooks, DB2 LOAD,
IMS CUSTDB, Account REST API, PRTN3270 host screens, credit bureau integration (virtualized).
Out of scope: real bureau connectivity, z/OS security (RACF), production scheduling (CA7/Control-M).

## 2. Approach (test pyramid)
| Layer | What | Tooling | Runs |
|---|---|---|---|
| Unit (TDD) | copybook parser, codec, DL/I, oracle, JSON | JUnit 5 + AssertJ | every commit |
| Component / batch | JCL + COBOL, File-AID compare, oracle regression | Cucumber + jclrun + File-AID lite | every commit |
| Integration | DB2 LOAD, IMS, API, virtual bureau | Cucumber + REST Assured + WireMock + JDBC | every commit |
| UI / host | green screen journeys, accessibility | Cucumber + Selenium + axe-core | every commit (headless) |
| Non-functional | batch volume, API latency, readiness, security | Cucumber @nfr | every commit; volume nightly in a real bank |
| Manual / exploratory | see manual-test-cases.csv | JTMF / Jira | per release |

## 3. Entry criteria
Build compiles; TDM profiles provision; environment health check UP; stories meet DoR.
## 4. Exit criteria
100 % of BR-xx COVERED - PASSING in the RTM; no open Sev 1/2; NFR thresholds met
(batch 100k transactions < 60 s; API p95 < 500 ms; zero serious/critical accessibility issues).
## 5. Environments and data
See test-data-and-environments.md.
## 6. Defect management
Automation writes Jira CSV (java/target/defects/jira-import.csv). Severity: Critical (data loss / wrong money),
High (business rule broken, no workaround), Medium, Low. Triage daily with dev + PO.
## 7. Risks
| Risk | Mitigation |
|---|---|
| Boundary rules (BR-04) slip in refactors | Boundary examples at three layers + baseline compare of every RC |
| Third-party bureau unavailable in test | WireMock virtual service with failure modes |
| Real mainframe access limited | Local JCL runner + GnuCOBOL for fast feedback; final run on z/OS test LPAR |
| Test data contains PII | Synthetic data + deterministic masking (DataMasker) |
## 8. Reporting
Cucumber HTML report, RTM (target/rtm.html), quality report (target/quality-report.html), requirements checklist.
