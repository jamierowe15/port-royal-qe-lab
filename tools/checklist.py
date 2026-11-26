#!/usr/bin/env python3
"""
checklist.py - proves every requirement in TD posting R_1523016 (Quality Engineer I -
Mainframe & API Testing) against evidence produced by this run of the lab.

Each requirement has one or more checks:
  tag:<id>      every Cucumber scenario tagged @<id> passed (and there is at least one)
  file:<path>   the artefact exists (and is not empty)
  grep:<path>:<regex>   the artefact contains the pattern
  units         the JUnit unit tests ran and passed
  cucumber      Cucumber ran and every scenario passed
  git           the lab is a git repository with at least one commit
  info          shown for context only (not a pass/fail check)

Writes target/requirements-checklist.md and prints the table. Exit code 0 = all PASS.
"""
import os
import re
import subprocess
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import rtm  # noqa: E402

ROOT = rtm.ROOT

CHECKS = [
    # ----------------------------------------------------------- responsibilities
    ("R01", "Test planning, design, automation and execution",
     ["file:docs/test-plan.md", "cucumber"]),
    ("R02", "Test data and environment requirements",
     ["file:docs/test-data-and-environments.md", "tag:R02"]),
    ("R03", "Analyze the end-to-end solution to develop in-scope tests",
     ["file:docs/test-solution-design.md", "file:docs/requirements.md", "tag:R03"]),
    ("R04", "Maintain automated/manual suites, traceability matrix, log defects",
     ["tag:R04", "file:target/rtm.csv", "file:docs/manual-test-cases.csv", "file:java/target/defects/jira-import.csv"]),
    ("R05", "Quick feedback and reporting on test results",
     ["file:java/target/cucumber-report.html", "file:target/quality-report.html", "tag:R05"]),
    ("R06", "Automation and test-management tools",
     ["grep:java/pom.xml:cucumber-java", "grep:java/pom.xml:junit-platform-suite", "file:docs/manual-test-cases.csv"]),
    ("R07", "Virtual assets / service virtualization",
     ["tag:R07", "grep:java/pom.xml:wiremock"]),
    ("R08", "Test data management and automated provisioning",
     ["tag:R08", "grep:java/src/main/java/com/portroyal/tdm/TestDataGenerator.java:provision"]),
    ("R09", "DevOps tools: SCM, service virtualization, monitoring",
     ["git", "file:Jenkinsfile", "file:.github/workflows/ci.yml", "tag:R07", "tag:readiness"]),
    ("R10", "Non-functional automation (performance, ORT, accessibility, security) in CI/CD/CT",
     ["tag:performance", "tag:readiness", "tag:accessibility", "tag:security", "grep:Jenkinsfile:Non-functional"]),
    ("R11", "End-to-end test solution design, knowledge base, early automation",
     ["file:docs/test-solution-design.md", "file:docs/knowledge-base.md"]),
    ("R12", "User stories, acceptance criteria, DoR / DoD",
     ["grep:docs/user-stories.md:Definition of Ready", "grep:docs/user-stories.md:Definition of Done",
      "grep:docs/user-stories.md:Acceptance criteria"]),
    ("R13", "BDD / TDD",
     ["cucumber", "units", "grep:java/src/test/java/com/portroyal/unit/PostingOracleTest.java:TDD"]),
    ("R14", "Quality reporting and analytics, bug prevention",
     ["file:target/quality-report.html", "file:target/quality-summary.json"]),
    ("R15", "Practice communities of interest",
     ["file:docs/community-of-practice.md"]),
    ("R16", "Proofs of concept for new test technology",
     ["file:docs/poc-service-virtualization.md", "file:docs/poc-llm-test-design.md"]),
    # ----------------------------------------------------------- required skills
    ("S1", "3-5 years QE experience with industry tools",
     ["info:experience requirement - this lab is portfolio evidence, not years of employment"]),
    ("S2", "Core Java: OOP, collections, exception handling",
     ["units", "grep:java/src/main/java/com/portroyal/copybook/CopybookException.java:extends Exception",
      "grep:java/src/main/java/com/portroyal/fileaid/FileAid.java:LinkedHashMap"]),
    ("S3-FILEAID", "Mainframe testing: File-AID / InSync",
     ["tag:S3-FILEAID"]),
    ("S3-COPYBOOK", "Mainframe testing: copybooks",
     ["tag:S3-COPYBOOK", "file:host/copybooks/ACCTREC.cpy"]),
    ("S3-JCL", "Mainframe testing: JCL",
     ["tag:S3-JCL", "file:host/jcl/ACCTDLY.jcl"]),
    ("S3-PROC", "Mainframe testing: PROCs",
     ["tag:S3-PROC", "file:host/proclib/ACCTPROC.prc", "grep:host/jcl/ACCTUNS.jcl:UPDATE.TRANIN"]),
    ("S3-IMS", "IMS testing",
     ["tag:S3-IMS"]),
    ("S3-DB2", "DB2 testing",
     ["tag:S3-DB2", "file:java/src/main/resources/db2/ddl.sql"]),
    ("S4", "Selenium for host automation",
     ["tag:S4"]),
    ("S5", "Cucumber framework",
     ["cucumber"]),
    ("S6", "REST Assured for API testing",
     ["tag:S6", "grep:java/pom.xml:rest-assured"]),
    ("S7", "SDLC, STLC and Agile",
     ["file:docs/sdlc-stlc-agile.md"]),
    ("S8", "Defect tracking - Jira / JTMF",
     ["tag:S8", "file:java/target/defects/jira-import.csv", "file:docs/manual-test-cases.csv"]),
    ("S9", "Analyze requirements and convert them into test scenarios",
     ["file:docs/requirements.md", "br-coverage"]),
    # ----------------------------------------------------------- nice to have
    ("N1", "CI/CD - Jenkins",
     ["grep:Jenkinsfile:pipeline", "grep:Jenkinsfile:mvn"]),
    ("N2", "Git and version control",
     ["git"]),
    ("N3", "Large Language Models",
     ["file:docs/poc-llm-test-design.md", "file:target/llm-drafts/US-04-overdraft-holds.feature"]),
]


def run_check(check, tagmap, scenarios, units):
    kind, _, arg = check.partition(":")
    if kind == "info":
        return None, arg
    if kind == "tag":
        sc = tagmap.get(arg, [])
        ok = bool(sc) and all(s["status"] == "passed" for s in sc)
        return ok, f"@{arg} {sum(s['status'] == 'passed' for s in sc)}/{len(sc)} scenarios passed"
    if kind == "file":
        p = os.path.join(ROOT, arg)
        ok = os.path.isfile(p) and os.path.getsize(p) > 0
        return ok, f"{arg} {'present' if ok else 'MISSING'}"
    if kind == "grep":
        path, _, pattern = arg.partition(":")
        p = os.path.join(ROOT, path)
        ok = os.path.isfile(p) and re.search(pattern, open(p, errors="ignore").read()) is not None
        return ok, f"{path} contains '{pattern}'" if ok else f"{path} lacks '{pattern}'"
    if kind == "units":
        ok = bool(units) and all(u["status"] == "passed" for u in units)
        return ok, f"JUnit {sum(u['status'] == 'passed' for u in units)}/{len(units)} passed"
    if kind == "cucumber":
        ok = bool(scenarios) and all(s["status"] == "passed" for s in scenarios)
        return ok, f"Cucumber {sum(s['status'] == 'passed' for s in scenarios)}/{len(scenarios)} scenarios passed"
    if kind == "git":
        try:
            n = subprocess.run(["git", "-C", ROOT, "rev-list", "--count", "HEAD"], capture_output=True,
                               text=True, check=True).stdout.strip()
            return int(n) > 0, f"git repository with {n} commit(s)"
        except (subprocess.CalledProcessError, ValueError, FileNotFoundError):
            return False, "not a git repository yet"
    if kind == "br-coverage":
        reqs = [r for r in rtm.load_requirements() if r["type"] == "business"]
        covered = [r["id"] for r in reqs if tagmap.get(r["id"]) and all(s["status"] == "passed" for s in tagmap[r["id"]])]
        return len(covered) == len(reqs), f"{len(covered)}/{len(reqs)} business rules have passing scenarios"
    return False, f"unknown check {check}"


def main():
    scenarios = rtm.load_scenarios()
    units = rtm.load_unit_tests()
    tagmap = rtm.by_tag(scenarios)
    lines = ["# Requirements checklist - TD Quality Engineer I, Mainframe & API Testing (R_1523016)", "",
             "| # | Requirement | Result | Evidence |", "|---|---|---|---|"]
    print()
    print("=" * 104)
    print(" PORT ROYAL QE LAB - REQUIREMENTS CHECKLIST  (TD R_1523016 Quality Engineer I - Mainframe & API Testing)")
    print("=" * 104)
    all_ok = True
    counts = {"PASS": 0, "FAIL": 0, "INFO": 0}
    for rid, text, checks in CHECKS:
        results = [run_check(c, tagmap, scenarios, units) for c in checks]
        oks = [r[0] for r in results if r[0] is not None]
        status = "INFO" if not oks else "PASS" if all(oks) else "FAIL"
        counts[status] += 1
        all_ok &= status != "FAIL"
        evidence = "; ".join(("" if r[0] is None else "[ok] " if r[0] else "[X] ") + r[1] for r in results)
        mark = {"PASS": "\033[32mPASS\033[0m", "FAIL": "\033[31mFAIL\033[0m", "INFO": "\033[33mINFO\033[0m"}[status]
        if not sys.stdout.isatty():
            mark = status
        print(f" [{mark}] {rid:<12} {text}")
        for r in results:
            print(f"          {'-' if r[0] is None else 'ok' if r[0] else 'XX'}  {r[1]}")
        lines.append(f"| {rid} | {text} | **{status}** | {evidence} |")
    print("-" * 104)
    print(f" {counts['PASS']} PASS   {counts['FAIL']} FAIL   {counts['INFO']} INFO")
    print("=" * 104)
    lines += ["", f"**{counts['PASS']} PASS, {counts['FAIL']} FAIL, {counts['INFO']} INFO**"]
    os.makedirs(os.path.join(ROOT, "target"), exist_ok=True)
    with open(os.path.join(ROOT, "target", "requirements-checklist.md"), "w") as f:
        f.write("\n".join(lines) + "\n")
    return 0 if all_ok else 1


if __name__ == "__main__":
    sys.exit(main())
