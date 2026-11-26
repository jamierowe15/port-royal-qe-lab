# Test data and environment requirements

## TDM profiles (`java ... Lab tdm provision <profile>`)
| Profile | Content | Used by |
|---|---|---|
| smoke | 8 hand-built accounts, 13 transactions - one per business rule incl. exact boundaries | most scenarios |
| regression | smoke + 500 generated accounts / 2,000 transactions (seed 26, reproducible) | oracle regression |
| volume | 20,000 accounts / 100,000 transactions | batch performance |

- Generated names come from `DataMasker` (deterministic, salted SHA-256 → fictional names); a scenario
  proves no generated record carries a non-dictionary name.
- One-off data changes are made the mainframe way: **File-AID edit** of a single field
  (e.g. freeze A000000005) - never by hand-editing bytes.
- Snapshots (`ACCT.MASTER.BASELINE`) keep the production-release output for candidate comparison.

## Environments
| Component | Lab | Bank equivalent |
|---|---|---|
| JCL / JES | host/tools/jclrun.py | z/OS JES2 test LPAR |
| COBOL | GnuCOBOL 3.x (`-std=ibm`) | Enterprise COBOL |
| Datasets | host/datasets/<DSN> (line sequential, fixed LRECL) | catalogued QSAM datasets |
| File-AID / InSync | File-AID lite (Java) | BMC File-AID / InSync |
| DB2 | H2 MODE=DB2 (default) or IBM Db2 Community (`-Pdb2`) | DB2 for z/OS |
| IMS | DL/I simulator | IMS DB (HIDAM) |
| Host screens | PRTN3270 web terminal | CICS via web 3270 emulator |
| Third party | WireMock | credit bureau UAT |

## Environment checks before a run (readiness)
Account API `/api/v1/health` = UP; PRTN3270 sign-on screen loads; ACCTUPD load module present;
TDM profile provisioned; WireMock running.
