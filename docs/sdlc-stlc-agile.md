# SDLC, STLC and Agile - how this lab follows them

## STLC phases and the artefacts here
| STLC phase | What was done | Artefact |
|---|---|---|
| Requirement analysis | Extracted BR-01..BR-11, raised open questions | requirements.md |
| Test planning | Scope, approach, entry/exit criteria, risks | test-plan.md |
| Test case design | Gherkin scenarios, boundary/equivalence tables, manual cases | features/, manual-test-cases.csv |
| Environment set-up | TDM profiles, virtual bureau, servers on free ports | test-data-and-environments.md |
| Execution | `run-lab.sh` / Jenkins pipeline | cucumber-report.html |
| Closure | RTM, quality report, defect log, checklist | target/ |

## SDLC position
Testing shifts left: acceptance criteria are written before code (DoR), unit tests are written first
for the oracle (TDD), and the pipeline runs every suite on every commit (shift-left + continuous testing).

## Agile ceremonies the QE engineer joins
- Refinement / three amigos - turn stories into Given/When/Then, agree the BR ids
- Sprint planning - QE tasks estimated with the story
- Daily stand-up - blocked tests, environment issues, defects
- Sprint review - demo the green pipeline and the RTM
- Retrospective - e.g. "the 2.1 boundary defect" → add baseline compare to the DoD
