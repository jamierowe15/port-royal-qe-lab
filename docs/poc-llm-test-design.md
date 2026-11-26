# POC - LLM-assisted test design

**Question:** can an LLM speed up turning user stories into Gherkin without lowering quality?

How it works: `tools/llm_test_designer.py US-04` sends the story with a prompt that requires boundary-value
analysis, negative cases and BR tags. Output lands in `target/llm-drafts/` - **never directly in the suite**.
Without an API key the tool uses a deterministic boundary-value generator so the pipeline still runs.

Review gate (automatic): has Feature/Scenario, Examples for outlines, a BR tag. Then a human:
1. maps every step to existing glue (no new step wording without a reason),
2. checks each expected result against the requirement, not the model's guess,
3. tags and moves the scenario into `features/`.

Findings and risks
- Useful for breadth: it reliably proposes the ±0.01 boundaries and the "after a previous hold" case.
- It can invent rules (e.g. a maximum hold amount) - which is why open questions are emitted as comments and the gate exists.
- No customer data is ever sent: stories and synthetic data only (bank data-handling rule).
- Recommendation: use for first drafts and review checklists; keep humans accountable for expected results.
