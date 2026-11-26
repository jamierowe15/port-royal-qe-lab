# POC - service virtualization for the credit bureau

**Question:** can a virtual service replace the bureau's UAT for day-to-day testing?

| Option | Setup | Failure modes on demand | Verdict |
|---|---|---|---|
| Real bureau UAT | VPN, shared, rate-limited | no | final integration only |
| Hand-written stub class | fast | needs code changes per case | brittle |
| **WireMock (chosen)** | one dependency, dynamic port | 500, timeout, malformed JSON, 404, request verification | adopted |

Findings
- Every bureau behaviour in US-05 became a one-line Given step; the 2-second timeout is proven with a 3-second fixed delay.
- Request verification (`X-Api-Key` sent exactly once) catches integration defects a stub would hide.
- Next: record/playback of the real UAT to seed stubs; contract tests so the stubs do not drift.
