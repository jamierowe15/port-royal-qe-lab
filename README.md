<a id="readme-top"></a>

<!-- polish:hero:start -->
<p align="center"><img src=".github/assets/banner.svg" alt="Port Royal QE Lab" width="100%"></p>
<p align="center">
  <a href="https://github.com/jamierowe15/port-royal-qe-lab/actions/workflows/ci.yml"><img alt="CI" src="https://github.com/jamierowe15/port-royal-qe-lab/actions/workflows/ci.yml/badge.svg"></a>
  <a href="java/src"><img alt="Top language" src="https://img.shields.io/github/languages/top/jamierowe15/port-royal-qe-lab?style=flat-square"></a>
  <a href="https://github.com/jamierowe15/port-royal-qe-lab/commits/main"><img alt="Last commit" src="https://img.shields.io/github/last-commit/jamierowe15/port-royal-qe-lab?style=flat-square"></a>
  <a href="LICENSE"><img alt="License: MIT" src="https://img.shields.io/badge/license-MIT-blue?style=flat-square"></a>
</p>
<p align="center"><b>Quality engineering lab for mainframe and API testing - automated test suites, test data, defects and reporting</b></p>
<p align="center"><code>Python</code> · <code>Java</code> · <code>COBOL</code> · <code>JCL</code> · <code>SQL</code> · <code>GitHub Actions</code></p>
<!-- polish:hero:end -->

# Port Royal QE Lab

**Mainframe & API test automation lab** built to cover every requirement in a *Quality Engineer I – Mainframe & API Testing* posting.

Port Royal Deposits is a small retail-deposits system with a nightly mainframe batch cycle,
DB2 and IMS databases, a 3270-style host screen and a REST API. Around it sits a full
test-automation framework of the kind a bank QE team runs: Java, Cucumber, REST Assured,
Selenium, WireMock and JUnit 5, plus copybook-driven dataset tooling, a traceability matrix and CI pipelines.

```
 TRAN.DAILY ─SORT─▶ ACCTUPD (COBOL, PROC ACCTPROC) ─▶ ACCT.MASTER.NEW ─LOAD─▶ DB2  PRQE.ACCOUNT / TXN_HISTORY
 ACCT.MASTER ─────▶                                ─▶ TXNLOG · REJECTS · REPORT
                                                   ─▶ IMS CUSTDB  CUSTOMER ▸ ACCOUNT ▸ TXN
       PRTN3270 green screen ◀── AccountService ──▶ Account REST API ──▶ credit bureau (WireMock)
```

<!-- polish:toc:start -->
## 📑 Contents

- [Run it (Windows 11 + WSL2 Ubuntu)](#-run-it-windows-11--wsl2-ubuntu)
- [What is in it](#-what-is-in-it)
- [Requirements coverage](#-requirements-coverage)
- [Honest notes – lab equivalents of bank tools](#-honest-notes--lab-equivalents-of-bank-tools)
- [Architecture diagram](#-architecture-diagram)
- [Roadmap](#-roadmap)
- [License](#-license)
<!-- polish:toc:end -->

## 🚀 Run it (Windows 11 + WSL2 Ubuntu)

```bash
bash port-royal-qe-lab.sh          # the single self-executing file: unpacks, installs, builds, tests, reports
# or, inside the repo:
bash run-lab.sh                    # full run
bash run-lab.sh --tags "@api"      # one slice
bash run-lab.sh --headed           # watch Selenium drive the host screens
bash run-lab.sh --demo             # then try the screens yourself: http://localhost:8086  (QEUSER1 / PORT2026)
```
The script installs JDK 17, Maven, GnuCOBOL, Python 3, Git and Chrome if they are missing, compiles the COBOL,
runs the batch, runs all suites, builds the reports and prints the **requirements checklist** (PASS/FAIL per
posting requirement, with the evidence behind each one).

## 🔹 What is in it

| Area | Files |
|---|---|
| COBOL batch | `host/cobol/ACCTUPD.cbl` – match-merge posting, 11 business rules, RC 0/4/12 |
| Copybooks | `host/copybooks/ACCTREC TRANREC TXNLOG ERRREC CUSTREC .cpy` |
| JCL / PROC | `host/jcl/ACCTDLY.jcl` (IEFBR14, SORT, PROC, IEBGENER, COND), `host/proclib/ACCTPROC.prc` (symbolics), `host/jcl/ACCTUNS.jcl` (PROC DD override) |
| JES | `host/tools/jclrun.py` – runs the JCL on Linux: symbolics, temp datasets, DISP, COND, IEF messages, MAXCC |
| File-AID / InSync | `java/.../fileaid/FileAid.java` – copybook browse, select, edit, validate (S0C7 hunt), keyed compare |
| DB2 | `java/.../db2/Db2Loader.java`, `resources/db2/ddl.sql` – LOAD + reconciliation, RI and check constraints |
| IMS | `java/.../ims/` – DL/I simulator (GU GN GNP GHU ISRT REPL DLET, status codes) for CUSTDB |
| Test data management | `java/.../tdm/` – smoke / regression / volume profiles, masking, independent test oracle |
| REST API | `java/.../api/AccountApiServer.java` – accounts, holds, customers (IMS), credit summary |
| Host screens | `java/.../host/GreenScreenServer.java` – PRTN3270 web 3270 terminal |
| BDD | `java/src/test/resources/features/` – 10 feature files, scenarios tagged with requirement ids |
| Step glue / page objects | `java/src/test/java/com/portroyal/steps`, `pages` |
| TDD | `java/src/test/java/com/portroyal/unit` – JUnit 5 |
| Reports | `tools/rtm.py` (RTM + quality report), `tools/checklist.py` (posting checklist) |
| LLM POC | `tools/llm_test_designer.py` – drafts Gherkin from a story; review gate |
| CI/CD | `Jenkinsfile`, `.github/workflows/ci.yml` |
| QE documents | `docs/` – requirements, user stories (DoR/DoD), test plan, solution design, TDM & environments, SDLC/STLC/Agile, knowledge base, POCs, manual cases, community talk |

## ✅ Requirements coverage

| Posting requirement | Where it is proven |
|---|---|
| Test planning, design, automation, execution | `docs/test-plan.md`, all feature files |
| Test data & environment requirements | `docs/test-data-and-environments.md`, TDM profiles, File-AID edit scenario |
| Analyze end-to-end solution | `docs/requirements.md`, `docs/test-solution-design.md` |
| Suites, traceability matrices, defects | `target/rtm.html`, `docs/manual-test-cases.csv`, `java/target/defects/` |
| Quick feedback / reporting | Cucumber HTML report, `target/quality-report.html` |
| Service virtualization | `08_service_virtualization.feature` (WireMock) |
| Test data management | `03_regression_oracle.feature`, `TestDataGenerator` |
| DevOps tools, SCM, monitoring | Git, Jenkinsfile, GitHub Actions, health check, job-status screen |
| Non-functional (performance, ORT, accessibility, security) in CI | `10_non_functional.feature`, axe-core scans, Jenkins NFR stage |
| User stories, AC, DoR / DoD | `docs/user-stories.md` |
| BDD / TDD | Gherkin features + JUnit 5 unit tests (oracle written test-first) |
| Core Java (OOP, collections, exceptions) | `java/src/main/java` – checked exceptions, records, enums, maps, streams |
| File-AID/InSync, copybook, JCL, PROCs, IMS, DB2 | features 01, 02, 04, 05, 06 |
| Selenium host automation | `09_host_screens.feature` + page objects |
| Cucumber | the whole suite |
| REST Assured | `07_account_api.feature`, `10_non_functional.feature` |
| SDLC / STLC / Agile | `docs/sdlc-stlc-agile.md` |
| Jira / JTMF | Jira CSV defect export, JTMF-style manual test case CSV |
| Requirements → test scenarios | `docs/requirements.md` boundary tables → tagged scenarios |
| Jenkins / Git / LLMs | `Jenkinsfile`, git history, `tools/llm_test_designer.py` + `docs/poc-llm-test-design.md` |

## 🧰 Honest notes – lab equivalents of bank tools
- COBOL is compiled with **GnuCOBOL** in IBM mode, not Enterprise COBOL; datasets are ASCII line-sequential files with fixed LRECLs.
- **jclrun.py** emulates the JES behaviour that matters for testing (COND, DISP, PROC expansion, symbolics) but is not z/OS.
- **File-AID lite** reproduces File-AID/InSync functions in Java so they can run inside automated tests.
- DB2 runs on **H2 in DB2 mode** by default; run against a real **IBM Db2** with
  `mvn verify -Pdb2 -Ddb2.url=jdbc:db2://localhost:50000/PRQEDB -Ddb2.user=db2inst1 -Ddb2.password=...`
  (for example the `icr.io/db2_community/db2` container).
- IMS is a **DL/I simulator** with real call semantics and status codes; there is no IMS region.
- The green screen is a **web-delivered 3270-style terminal**, the way many banks expose host screens to browsers.

Same tests, same techniques. On z/OS the JCL, copybooks and Gherkin carry over; only the runners change.

<!-- polish:diagram -->
## 🏗️ Architecture diagram

```mermaid
flowchart LR
  TD[("TRAN.DAILY")] -->|SORT| AU["ACCTUPD COBOL, PROC ACCTPROC"]
  AM[("ACCT.MASTER")] --> AU
  AU --> NEW[("ACCT.MASTER.NEW")]
  NEW -->|LOAD| DB2[("DB2 ACCOUNT / TXN_HISTORY")]
  AU --> OUT[("TXNLOG, REJECTS, REPORT")]
  AU --> IMS[("IMS CUSTDB")]
  SVC["AccountService"] --> SCR["PRTN3270 green screen"]
  SVC --> RAPI["Account REST API"]
  RAPI --> CB["Credit bureau - WireMock"]
  subgraph TESTS["Test automation"]
    CU["Cucumber + JUnit 5"]
    RA["REST Assured"]
    SE["Selenium"]
    FA["Copybook dataset tools"]
  end
  RA -.-> RAPI
  SE -.-> SCR
  FA -.-> NEW
  CU -.-> AU
```

<!-- polish:roadmap -->
## 🗺️ Roadmap

- [ ] Test-results trend dashboard
- [ ] Contract tests for every API
- [ ] Performance tests in CI

## 📄 License

[MIT](LICENSE) © 2026 Jamie Rowe

<!-- polish:footer:start -->
---

<p align="center">Built by <a href="https://github.com/jamierowe15">Jamie Rowe</a> · <a href="https://github.com/jamierowe15?tab=repositories">More projects</a> · <a href="#readme-top">Back to top ↑</a></p>
<!-- polish:footer:end -->
