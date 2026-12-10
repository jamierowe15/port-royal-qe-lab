#!/usr/bin/env python3
"""
llm_test_designer.py - POC: use a Large Language Model to draft Gherkin scenarios
from a user story, then put the draft through a review gate before anyone trusts it.

  python3 tools/llm_test_designer.py US-04            # uses an LLM if LLM_API_URL and LLM_API_KEY are set
  python3 tools/llm_test_designer.py US-04 --offline  # deterministic boundary-value fallback

The draft goes to target/llm-drafts/<story>.feature. It is NOT copied into the suite:
a QE engineer reviews it, maps each step to existing glue and tags it with the
requirement id (see docs/poc-llm-test-design.md for the findings).
"""
import argparse
import json
import os
import re
import sys
import urllib.request

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
OUT = os.path.join(ROOT, "target", "llm-drafts")

PROMPT = """You are a senior quality engineer at a Canadian bank.
Write Cucumber Gherkin scenarios for the user story below.
Rules:
- Use boundary value analysis and equivalence partitioning on every numeric rule.
- Include negative scenarios (invalid input, unauthorised user, unavailable dependency).
- Use a Scenario Outline with an Examples table where values vary.
- Tag every scenario with the business rule id it proves (for example @BR-04).
- Do not invent business rules that are not in the story; list open questions as comments.
- Output only the .feature file content.

USER STORY
{story}
"""

SLUGS = {"US-01": "daily-posting", "US-02": "reject-reasons", "US-03": "teller-inquiry",
         "US-04": "overdraft-holds", "US-05": "credit-summary"}


def read_story(story_id):
    text = open(os.path.join(ROOT, "docs", "user-stories.md")).read()
    m = re.search(rf"^## {re.escape(story_id)}\b.*?(?=^## |\Z)", text, re.S | re.M)
    if not m:
        sys.exit(f"story {story_id} not found in docs/user-stories.md")
    return m.group(0).strip()


def call_llm(prompt):
    """Any OpenAI-compatible chat-completions endpoint (cloud or self-hosted)."""
    url = os.environ["LLM_API_URL"]
    key = os.environ["LLM_API_KEY"]
    model = os.environ.get("LLM_MODEL", "default")
    req = urllib.request.Request(
        url,
        data=json.dumps({"model": model, "max_tokens": 2000,
                         "messages": [{"role": "user", "content": prompt}]}).encode(),
        headers={"Authorization": f"Bearer {key}", "api-key": key, "content-type": "application/json"})
    with urllib.request.urlopen(req, timeout=60) as r:
        body = json.load(r)
    text = body["choices"][0]["message"]["content"] or ""
    return re.sub(r"^```(?:gherkin)?\s*|\s*```$", "", text.strip()), f"LLM ({model})"


def offline_draft(story):
    """Deterministic stand-in: boundary values around every money amount found in the story."""
    amounts = sorted({float(a.replace(",", "")) for a in re.findall(r"\$([\d,]+\.\d{2})", story)})
    rows = []
    for a in amounts:
        for delta, label in ((-0.01, "just below"), (0.0, "exactly at"), (0.01, "just above")):
            rows.append((f"{a + delta:.2f}", f"{label} {a:.2f}"))
    rows = rows or [("0.01", "smallest amount")]
    rules = sorted(set(re.findall(r"BR-\d{2}", story))) or ["BR-??"]
    tags = " ".join("@" + r for r in rules)
    lines = [f"# DRAFT generated offline by boundary-value analysis from {story.splitlines()[0][3:]}",
             "# Review gate: map each step to existing glue, fill the expected column, then tag and move it.",
             f"@draft {tags}",
             "Feature: " + story.splitlines()[0][3:].strip(), "",
             "  Scenario Outline: Amount <amount> (<why>)",
             "    Given I am authenticated as a teller",
             "    When I POST \"/api/v1/accounts/<account>/holds\" with JSON:",
             "      \"\"\"",
             "      {\"amount\": <amount>}",
             "      \"\"\"",
             "    Then the response status is <status>", "",
             "    Examples:",
             "      | account    | amount | why | status |"]
    lines += [f"      | A000000008 | {amt} | {why} | TODO |" for amt, why in rows]
    lines += ["", "  # Open questions for the team:",
              "  #  - Do pending holds count against the overdraft limit?",
              "  #  - Is a hold on a frozen account a 409 or a 422?"]
    return "\n".join(lines) + "\n", "offline boundary-value generator"


def review_gate(feature):
    """Cheap structural checks before a human looks at it."""
    problems = []
    if not re.search(r"^\s*Feature:", feature, re.M):
        problems.append("no Feature:")
    if not re.search(r"^\s*Scenario( Outline)?:", feature, re.M):
        problems.append("no Scenario")
    if not re.search(r"@BR-\d{2}", feature):
        problems.append("no business-rule tag")
    if "Scenario Outline" in feature and "Examples:" not in feature:
        problems.append("Scenario Outline without Examples")
    return problems


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("story", nargs="?", default="US-04")
    ap.add_argument("--offline", action="store_true")
    a = ap.parse_args()
    story = read_story(a.story)
    if a.offline or not (os.environ.get("LLM_API_URL") and os.environ.get("LLM_API_KEY")):
        feature, source = offline_draft(story)
    else:
        try:
            feature, source = call_llm(PROMPT.format(story=story))
        except Exception as e:  # network / quota problems must not break the pipeline
            print(f"LLM call failed ({e}); using the offline generator")
            feature, source = offline_draft(story)
    os.makedirs(OUT, exist_ok=True)
    path = os.path.join(OUT, f"{a.story}-{SLUGS.get(a.story, 'story')}.feature")
    with open(path, "w") as f:
        f.write(feature)
    problems = review_gate(feature)
    print(f"draft written to {os.path.relpath(path, ROOT)} by {source}")
    print("review gate: " + ("passed structural checks - needs human review" if not problems else "; ".join(problems)))
    return 0


if __name__ == "__main__":
    sys.exit(main())
