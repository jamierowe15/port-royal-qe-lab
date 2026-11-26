# Knowledge base

## Running pieces on their own
```bash
python3 host/tools/jclrun.py host/jcl/ACCTDLY.jcl                    # submit the job
python3 host/tools/jclrun.py host/jcl/ACCTDLY.jcl --set REL=2.1      # release candidate
cat host/sysout/PRACCTD/JESMSGLG.txt                                 # job log
cd java && mvn -q exec:java -Dexec.args="fileaid browse ACCTREC PRQE.TEST.ACCT.MASTER.NEW 3"
cd java && mvn -q exec:java -Dexec.args="fileaid compare ACCTREC PRQE.TEST.ACCT.MASTER PRQE.TEST.ACCT.MASTER.NEW ACCT-ID"
cd java && mvn -q exec:java -Dexec.args="ims dump"
cd java && mvn verify -Dcucumber.filter.tags="@api and not @nfr"     # a slice of the suite
cd java && mvn verify -Dheadless=false -Dcucumber.filter.tags="@host" # watch Selenium drive the screens
```

## Reading results
- RC 4 from STEP020 is normal: it means rejects were written. RC 12 = input problem, 16 = JCL error.
- `FLUSH` in job.json = step bypassed by COND (IEF202I in the log).
- IMS status codes: blank OK, GE not found, GB end of DB, GP no parentage, II duplicate, DJ no get-hold, DA key change.
- SQLSTATE 23xxx = integrity violation (23503 FK on Db2, 23506 on H2, 23513 check constraint).

## Known lab differences from a real mainframe
- Datasets are line-sequential ASCII, not EBCDIC; the codec also decodes EBCDIC-style overpunch.
- jclrun supports a subset of JCL (no GDGs, no IF/THEN/ELSE, no INCLUDE members).
- The DL/I simulator has no locking, logging or secondary indexes.

## Troubleshooting
| Symptom | Fix |
|---|---|
| `SessionNotCreated` from ChromeDriver | `google-chrome --version`; re-run `run-lab.sh` (it installs Chrome); Selenium Manager fetches the driver |
| COBOL compile error | `cobc -x -std=ibm -I host/copybooks host/cobol/ACCTUPD.cbl` to see it |
| Port in use | servers use free ports in tests; `Lab servers 9085 9086` for the demo |
