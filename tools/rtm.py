#!/usr/bin/env python3
"""
rtm.py - Requirements Traceability Matrix + quality report for the Port Royal QE Lab.

Reads   docs/requirements.csv                  (business + posting requirements)
        java/target/cucumber.json              (BDD results, tags = requirement ids)
        java/target/surefire-reports/*.xml     (JUnit unit tests)
        java/target/defects/jira-import.csv    (defects logged by the automation)
Writes  target/rtm.csv  target/rtm.html  target/quality-report.html  target/quality-summary.json
"""
import csv
import glob
import html
import json
import os
import sys
import xml.etree.ElementTree as ET
from collections import defaultdict
from datetime import datetime

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
OUT = os.path.join(ROOT, "target")


def load_requirements():
    with open(os.path.join(ROOT, "docs", "requirements.csv"), newline="") as f:
        return list(csv.DictReader(f))


def load_scenarios():
    """Scenarios from every java/target/cucumber*.json (the CI stages each write one)."""
    out = []
    for path in sorted(glob.glob(os.path.join(ROOT, "java", "target", "cucumber*.json"))):
        try:
            with open(path) as f:
                out += _scenarios(json.load(f))
        except (json.JSONDecodeError, OSError):
            print(f"warning: could not read {path}")
    return out


def _scenarios(features):
    """Return a list of scenarios: name, feature, tags, status, duration_ms, failed_step."""
    out = []
    for feat in features:
        pending_bg = []
        for el in feat.get("elements", []):
            steps = el.get("steps", []) + el.get("before", []) + el.get("after", [])
            if el.get("type") == "background":
                pending_bg = steps
                continue
            all_steps = pending_bg + steps
            pending_bg = []
            statuses = [s.get("result", {}).get("status", "undefined") for s in all_steps]
            if statuses and all(s == "passed" for s in statuses):
                status = "passed"
            elif any(s == "failed" for s in statuses):
                status = "failed"
            else:
                status = "skipped" if statuses else "undefined"
            failed = next((s.get("name", "") for s in all_steps
                           if s.get("result", {}).get("status") == "failed"), "")
            err = next((s.get("result", {}).get("error_message", "") for s in all_steps
                        if s.get("result", {}).get("status") == "failed"), "")
            dur = sum(s.get("result", {}).get("duration", 0) for s in all_steps) / 1e6
            tags = sorted({t["name"].lstrip("@") for t in el.get("tags", [])})
            out.append({"feature": feat.get("name", ""), "name": el.get("name", ""), "tags": tags,
                        "status": status, "duration_ms": round(dur), "failed_step": failed,
                        "error": err.splitlines()[0][:300] if err else ""})
    return out


def load_unit_tests():
    tests = []
    for x in glob.glob(os.path.join(ROOT, "java", "target", "surefire-reports", "TEST-*.xml")):
        if "RunCucumberTest" in x:
            continue
        root = ET.parse(x).getroot()
        for tc in root.iter("testcase"):
            failed = tc.find("failure") is not None or tc.find("error") is not None
            skipped = tc.find("skipped") is not None
            tests.append({"class": tc.get("classname", ""), "name": tc.get("name", ""),
                          "status": "failed" if failed else "skipped" if skipped else "passed"})
    return tests


def load_defects():
    p = os.path.join(ROOT, "java", "target", "defects", "jira-import.csv")
    if not os.path.exists(p):
        return []
    with open(p, newline="") as f:
        return list(csv.DictReader(f))


def by_tag(scenarios):
    m = defaultdict(list)
    for s in scenarios:
        for t in s["tags"]:
            m[t].append(s)
    return m


def coverage(req_id, tagmap):
    sc = tagmap.get(req_id, [])
    passed = sum(1 for s in sc if s["status"] == "passed")
    failed = sum(1 for s in sc if s["status"] == "failed")
    if not sc:
        status = "NOT COVERED BY AUTOMATION"
    elif failed:
        status = "FAILING"
    elif passed == len(sc):
        status = "COVERED - PASSING"
    else:
        status = "COVERED - INCOMPLETE"
    return sc, passed, failed, status


def main():
    os.makedirs(OUT, exist_ok=True)
    reqs = load_requirements()
    scenarios = load_scenarios()
    units = load_unit_tests()
    defects = load_defects()
    tagmap = by_tag(scenarios)

    rows = []
    for r in reqs:
        sc, passed, failed, status = coverage(r["id"], tagmap)
        rows.append({**r, "scenarios": len(sc), "passed": passed, "failed": failed, "status": status,
                     "scenario_names": " | ".join(sorted({s["name"] for s in sc}))})
    with open(os.path.join(OUT, "rtm.csv"), "w", newline="") as f:
        w = csv.DictWriter(f, fieldnames=["id", "type", "source", "requirement", "scenarios", "passed",
                                          "failed", "status", "scenario_names"])
        w.writeheader()
        w.writerows(rows)

    total = len(scenarios)
    passed = sum(1 for s in scenarios if s["status"] == "passed")
    failed = [s for s in scenarios if s["status"] == "failed"]
    u_pass = sum(1 for u in units if u["status"] == "passed")
    groups = {}
    for g in ["mainframe", "batch", "fileaid", "regression", "defect", "db2", "ims", "api", "virtualization",
              "host", "ui", "nfr", "performance", "readiness", "accessibility", "security", "negative", "smoke"]:
        sc = tagmap.get(g, [])
        if sc:
            groups[g] = {"total": len(sc), "passed": sum(1 for s in sc if s["status"] == "passed")}
    br = [r for r in rows if r["type"] == "business"]
    summary = {
        "generated": datetime.now().isoformat(timespec="seconds"),
        "scenarios": {"total": total, "passed": passed, "failed": len(failed),
                      "pass_rate": round(100.0 * passed / total, 1) if total else 0.0},
        "unit_tests": {"total": len(units), "passed": u_pass},
        "business_rules_covered": sum(1 for r in br if r["scenarios"] > 0),
        "business_rules_total": len(br),
        "defects_logged": len(defects),
        "by_area": groups,
        "slowest": sorted(({"name": s["name"], "ms": s["duration_ms"]} for s in scenarios),
                          key=lambda x: -x["ms"])[:5],
        "failures": [{"scenario": s["name"], "step": s["failed_step"], "error": s["error"]} for s in failed],
    }
    with open(os.path.join(OUT, "quality-summary.json"), "w") as f:
        json.dump(summary, f, indent=2)

    write_rtm_html(rows)
    write_quality_html(summary, defects)
    print(f"RTM: {len(rows)} requirements, {total} scenarios ({passed} passed, {len(failed)} failed), "
          f"{len(units)} unit tests ({u_pass} passed), {len(defects)} defect(s) logged")
    print(f"     target/rtm.csv  target/rtm.html  target/quality-report.html")
    return 0


STYLE = """<style>body{font-family:Segoe UI,Arial,sans-serif;margin:2rem;color:#1b1f23}
h1{color:#0b3d2e}table{border-collapse:collapse;width:100%;font-size:.9rem}
th,td{border:1px solid #d0d7de;padding:.35rem .5rem;text-align:left;vertical-align:top}
th{background:#0b3d2e;color:#fff}.ok{color:#1a7f37;font-weight:600}.bad{color:#cf222e;font-weight:600}
.warn{color:#9a6700;font-weight:600}.tiles{display:flex;gap:1rem;flex-wrap:wrap;margin:1rem 0}
.tile{border:1px solid #d0d7de;border-radius:8px;padding:.8rem 1.2rem;min-width:10rem}
.tile b{display:block;font-size:1.6rem}</style>"""


def cls(status):
    return "ok" if "PASSING" in status else "bad" if "FAIL" in status else "warn"


def write_rtm_html(rows):
    body = ["<!DOCTYPE html><html lang='en'><head><meta charset='utf-8'><title>Port Royal QE Lab - RTM</title>",
            STYLE, "</head><body><h1>Requirements Traceability Matrix</h1>",
            f"<p>Generated {datetime.now():%Y-%m-%d %H:%M}. Requirement ids are Cucumber tags on the scenarios that prove them.</p>",
            "<table><tr><th>ID</th><th>Type</th><th>Requirement</th><th>Scenarios</th><th>Status</th><th>Scenario names</th></tr>"]
    for r in rows:
        body.append(f"<tr><td>{r['id']}</td><td>{r['type']}</td><td>{html.escape(r['requirement'])}</td>"
                    f"<td>{r['passed']}/{r['scenarios']}</td><td class='{cls(r['status'])}'>{r['status']}</td>"
                    f"<td>{html.escape(r['scenario_names'])}</td></tr>")
    body.append("</table></body></html>")
    with open(os.path.join(OUT, "rtm.html"), "w") as f:
        f.write("\n".join(body))


def write_quality_html(s, defects):
    sc = s["scenarios"]
    tiles = [("Scenarios", f"{sc['passed']}/{sc['total']}"), ("Pass rate", f"{sc['pass_rate']}%"),
             ("Unit tests", f"{s['unit_tests']['passed']}/{s['unit_tests']['total']}"),
             ("Business rules covered", f"{s['business_rules_covered']}/{s['business_rules_total']}"),
             ("Defects logged", str(s["defects_logged"]))]
    b = ["<!DOCTYPE html><html lang='en'><head><meta charset='utf-8'><title>Port Royal QE Lab - Quality report</title>",
         STYLE, "</head><body><h1>Quality report</h1><div class='tiles'>"]
    b += [f"<div class='tile'>{k}<b>{v}</b></div>" for k, v in tiles]
    b.append("</div><h2>Results by area</h2><table><tr><th>Area (tag)</th><th>Passed</th><th>Total</th></tr>")
    for k, v in s["by_area"].items():
        b.append(f"<tr><td>@{k}</td><td>{v['passed']}</td><td>{v['total']}</td></tr>")
    b.append("</table><h2>Slowest scenarios</h2><table><tr><th>Scenario</th><th>ms</th></tr>")
    b += [f"<tr><td>{html.escape(x['name'])}</td><td>{x['ms']}</td></tr>" for x in s["slowest"]]
    b.append("</table><h2>Failures</h2>")
    if s["failures"]:
        b.append("<table><tr><th>Scenario</th><th>Step</th><th>Error</th></tr>")
        b += [f"<tr><td>{html.escape(f['scenario'])}</td><td>{html.escape(f['step'])}</td><td>{html.escape(f['error'])}</td></tr>"
              for f in s["failures"]]
        b.append("</table>")
    else:
        b.append("<p class='ok'>None.</p>")
    b.append("<h2>Defects found by the automation (Jira import)</h2>")
    if defects:
        b.append("<table><tr><th>Summary</th><th>Severity</th><th>Affects</th><th>Requirement</th></tr>")
        b += [f"<tr><td>{html.escape(d['Summary'])}</td><td>{d['Severity']}</td><td>{d['Affects Version/s']}</td>"
              f"<td>{d['Requirement']}</td></tr>" for d in defects]
        b.append("</table>")
    b.append("<h2>Bug-prevention notes</h2><ul>"
             "<li>Boundary values (BR-04) are checked in batch, API and oracle layers - the 2.1 defect was a boundary slip.</li>"
             "<li>File-AID validate runs before the batch to catch S0C7 data early.</li>"
             "<li>Every production defect should add a scenario tagged with its requirement id.</li></ul>")
    b.append("</body></html>")
    with open(os.path.join(OUT, "quality-report.html"), "w") as f:
        f.write("\n".join(b))


if __name__ == "__main__":
    sys.exit(main())
