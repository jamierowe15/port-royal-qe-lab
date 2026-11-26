# User stories, acceptance criteria, DoR and DoD

Stories were refined with the (imaginary) dev team in three-amigos sessions.
Acceptance criteria are written so they become the Gherkin in `java/src/test/resources/features`.

## Definition of Ready (story can enter a sprint)
- [ ] Business rule ids identified (BR-xx) and the rule text agreed
- [ ] Acceptance criteria written as Given/When/Then, including at least one negative case
- [ ] Test data needs known (TDM profile or File-AID edit) and environments available
- [ ] Dependencies identified, and virtual services agreed for anything not built yet
- [ ] Copybook / API contract changes attached
- [ ] Estimated by the team; QE effort included

## Definition of Done (story can be closed)
- [ ] Code reviewed and merged; build green in Jenkins
- [ ] All acceptance-criteria scenarios automated, tagged with the BR id, and passing in CI
- [ ] Unit tests added for new logic (TDD where practical)
- [ ] RTM shows the BR as COVERED - PASSING
- [ ] Non-functional checks still passing (performance, accessibility, security)
- [ ] No open Sev 1/2 defects; lower severities triaged with the PO
- [ ] Knowledge base updated (docs/knowledge-base.md)

---

## US-01 Nightly posting
As deposits operations I want PRACCTD to post every valid transaction so that balances are right at 8 a.m.
Acceptance criteria:
- Given the smoke data, when PRACCTD runs, then MAXCC is 4 and STEP020 posts 6 and rejects 7 (BR-09)
- Given only valid transactions, when PRACCTD runs, then MAXCC is 0 and STEP040 is bypassed (BR-10)
- Given the master is missing, when PRACCTD runs, then the job fails with a JCL error and nothing posts

## US-02 Reject reasons
As a back-office clerk I want each rejected transaction to carry a reason code so that I can fix it.
Acceptance criteria:
- R001 unknown account (BR-01), R002 closed (BR-02), R003 frozen (BR-03), R004 insufficient funds (BR-04),
  R005 close with balance (BR-05), R006 bad code (BR-06), R007 non-numeric amount (BR-07)

## US-03 Teller account inquiry
As a teller I want to look up an account on the host screen so that I can answer a client at the counter.
Acceptance criteria:
- Valid sign-on shows PRMNU00; invalid shows PRS001E
- Option 1 + account shows balance, available and status (BR-04 available = balance + OD − holds)
- PF3 returns to the menu; PF3 on the menu signs off
- Screens cannot be reached without a session; screens meet WCAG 2.1 AA (no serious/critical axe issues)

## US-04 Overdraft holds
As a digital channel I want to place a hold on an account so that a pending card payment cannot be spent twice.
Business rule BR-04: a hold is accepted when amount ≤ available funds (balance + overdraft limit − existing holds).
Acceptance criteria:
- On A000000008 (balance $75.25, no overdraft) a hold of $75.25 is accepted and available becomes $0.00
- A hold of $75.26 is refused with HTTP 422 HOLD422
- A further hold of $0.01 after the full hold is refused with 422
- Zero, negative or 3-decimal amounts are refused with 400 HOLD400; frozen accounts with 409 HOLD409
- Read-only users get 403; missing token 401

## US-05 Credit summary
As a lending officer I want a customer's bureau risk tier so that I can pre-screen an application.
Acceptance criteria:
- Score ≥ 720 → LOW, 620-719 → MEDIUM, < 620 → HIGH (boundaries 720/719/620/619 tested)
- Bureau 5xx or slower than 2 s → 503 DEP503; malformed reply → 502 DEP502; no file → 404 BUREAU404
- The API key header is always sent to the bureau
