# Talking points - how this lab maps to the role

- **"Tell me about mainframe testing you've done."** Built a posting cycle: JCL with SORT, a catalogued PROC
  with symbolics and a DD override (`UPDATE.TRANIN`), COND logic, COBOL match-merge. Tested with copybook-driven
  File-AID-style browse/edit/validate/compare, DB2 reconciliation and IMS DL/I status codes.
- **"How do you know your expected results are right?"** An independent oracle plus a production baseline
  compare - 508 accounts, zero differences; the 2.1 candidate's `>=` slip was caught on exactly 3 accounts.
- **"Selenium for host automation?"** Page objects per screen id, PF3 via the F3 key, explicit waits on
  screen refresh, screenshots on failure, axe-core accessibility on every screen.
- **"API testing?"** REST Assured with JSON-schema contracts, boundary tables for holds, auth/role negatives,
  headers, and a WireMock bureau for 500/timeout/malformed/404.
- **"Defects?"** Automation writes Jira-importable CSV + a markdown report with steps, expected, actual, evidence.
- **"CI/CD?"** Jenkinsfile and GitHub Actions run unit → functional → non-functional stages and publish the RTM.
- Be honest about the gaps: lab equivalents (GnuCOBOL, H2/Db2 Community, DL/I simulator, File-AID lite)
  rather than production z/OS tools; happy to complete any technical assessment.
