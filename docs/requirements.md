# Requirements analysis - Port Royal Deposits nightly cycle

This is the "analyze the end-to-end proposed solution" step: the business rules
below were extracted from the ACCTUPD program specification, the PRACCTD JCL and
the API contract, then each one was turned into test scenarios (equivalence
partitions + boundary values) and tagged so the RTM can trace them.

## System under test

```
 TRAN.DAILY ──SORT──▶ ACCTUPD (COBOL) ──▶ ACCT.MASTER.NEW ──LOAD──▶ DB2 PRQE.ACCOUNT / TXN_HISTORY
 ACCT.MASTER ───────▶   PROC ACCTPROC  ──▶ TXNLOG / REJECTS / REPORT        │
                                        ──▶ IMS CUSTDB (CUSTOMER▸ACCOUNT▸TXN)
                                                    │
            PRTN3270 green screen ◀── AccountService ──▶ Account REST API ──▶ credit bureau (3rd party)
```

## Business rules and derived scenarios

| ID | Rule | Partitions / boundaries tested | Where |
|---|---|---|---|
| BR-01 | Unknown account → R001 | account on master / not on master | batch outline, oracle |
| BR-02 | Closed account → R002 | status A / C | batch outline |
| BR-03 | Frozen account → R003 | status A / F; File-AID edit to F | batch, File-AID |
| BR-04 | Withdrawal allowed when amount ≤ balance + OD limit (− holds) | **exactly equal** (allowed), +0.01 (refused), overdrawn account using remaining OD | batch, API holds outline, oracle, release-candidate regression |
| BR-05 | Close only at zero balance | 0.00 / 75.25 | batch |
| BR-06 | Unknown tran code → R006 | DP WD FE CL / XX | batch |
| BR-07 | Non-numeric amount → R007 (no S0C7) | numeric / `0000ABC00` | batch, File-AID validate |
| BR-08 | Posted txn sets last-txn date | posted / rejected | batch outline |
| BR-09 | Control totals reconcile (read = posted + rejected; report = log; DB2 = master) | — | batch, DB2 |
| BR-10 | STEP040 runs only when STEP020 RC > 0 | RC 0 / RC 4 | batch (COND) |
| BR-11 | Out-of-sequence input → RC 12 | sorted / unsorted (PROC DD override) | batch |

## Open questions raised with the team (examples of requirement review)
1. Should pending online holds be visible to the batch (they are not today, so a hold can be "spent" twice overnight)?
2. A fee (FE) can take an account past its overdraft limit - is that intended?
3. What is the retention for ACCT.REJECTS.BKUP?
