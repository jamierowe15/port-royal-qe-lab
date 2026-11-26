#!/usr/bin/env python3
"""
jclrun.py - a small JES-style JCL interpreter for the Port Royal QE Lab.

It runs a useful subset of z/OS JCL on Linux so batch jobs can be tested
without a mainframe:

  * JOB / EXEC PGM= / EXEC <proc> / DD / SET / JCLLIB / PROC / PEND
  * continuation cards, //* comments, in-stream data (DD * ... /*)
  * symbolic parameters (&HLQ, &HLQ.., PROC defaults, EXEC overrides)
  * temporary datasets (&&NAME) with PASS / DELETE
  * DISP=(status,normal,abnormal) incl. NEW on an existing dataset -> JCL error
  * COND= on EXEC (code,op[,step[.procstep]]) ... applied JES-style
  * utilities: IEFBR14, SORT (SORT FIELDS / INCLUDE COND / SUM FIELDS=NONE),
    IEBGENER; user programs are loaded from STEPLIB (GnuCOBOL executables)

Dataset catalog: DSN  PRQE.TEST.ACCT.MASTER  ->  host/datasets/PRQE.TEST.ACCT.MASTER
                 PRQE.LOADLIB               ->  host/loadlib/
                 PRQE.PROCLIB               ->  host/proclib/<MEMBER>.prc

Output: host/sysout/<JOBNAME>/  (JESMSGLG.txt, <step>.<dd>.txt, job.json)
Exit code = highest condition code (MAXCC); 16 for a JCL error.
"""
import argparse
import json
import os
import re
import shlex
import subprocess
import sys
from datetime import datetime
from pathlib import Path

HOST = Path(__file__).resolve().parent.parent
DATASETS = HOST / "datasets"
SYSOUT = HOST / "sysout"
LIBS = {"PRQE.LOADLIB": HOST / "loadlib", "PRQE.PROCLIB": HOST / "proclib"}


class JclError(Exception):
    pass


# --------------------------------------------------------------------------- parsing
def split_operands(text):
    """Split 'A=1,B=(X,Y),C='a,b'' on top-level commas."""
    out, depth, cur, quote = [], 0, "", False
    for ch in text:
        if ch == "'" :
            quote = not quote
        if not quote:
            if ch == "(":
                depth += 1
            elif ch == ")":
                depth -= 1
            elif ch == "," and depth == 0:
                out.append(cur)
                cur = ""
                continue
        cur += ch
    if cur:
        out.append(cur)
    return out


def parse_keywords(operands):
    pos, kw = [], {}
    for op in split_operands(operands):
        if "=" in op and not op.startswith("'"):
            k, v = op.split("=", 1)
            kw[k.strip().upper()] = v.strip()
        elif op.strip():
            pos.append(op.strip())
    return pos, kw


def strip_parens(v):
    v = v.strip()
    if v.startswith("(") and v.endswith(")"):
        v = v[1:-1]
    return [x.strip() for x in split_operands(v)]


def operand_field(rest):
    """Return the operand field of a card, dropping trailing comments."""
    out, quote = "", False
    for ch in rest:
        if ch == "'":
            quote = not quote
        if ch == " " and not quote:
            break
        out += ch
    return out


def read_cards(lines):
    """Yield statements: dict(name, op, operands, instream) with continuations joined."""
    stmts, i = [], 0
    lines = [l.rstrip("\n")[:72] for l in lines]
    while i < len(lines):
        line = lines[i]
        if line.startswith("//*") or not line.strip():
            i += 1
            continue
        if line.strip() == "//":
            break
        if not line.startswith("//"):
            raise JclError(f"line {i+1}: expected // card: {line!r}")
        body = line[2:]
        name = ""
        if body and body[0] != " ":
            name, _, body = body.partition(" ")
        body = body.lstrip()
        op, _, rest = body.partition(" ")
        operands = operand_field(rest.lstrip())
        while operands.endswith(","):
            i += 1
            nxt = lines[i]
            if not nxt.startswith("// ") and not nxt.startswith("//\t"):
                raise JclError(f"line {i+1}: bad continuation")
            operands += operand_field(nxt[2:].lstrip())
        stmt = {"name": name.upper(), "op": op.upper(), "operands": operands, "instream": None}
        i += 1
        if op.upper() == "DD" and (operands.startswith("*") or operands.startswith("DATA")):
            data = []
            while i < len(lines) and not lines[i].startswith("/*") and not lines[i].startswith("//"):
                data.append(lines[i])
                i += 1
            if i < len(lines) and lines[i].startswith("/*"):
                i += 1
            stmt["instream"] = data
        stmts.append(stmt)
    return stmts


def substitute(text, symbols):
    """Resolve &SYM and &SYM. (period delimiter). && temp names are left alone."""
    def repl(m):
        name = m.group(1).upper()
        if name not in symbols:
            raise JclError(f"undefined symbolic parameter &{name}")
        return symbols[name]
    text = text.replace("&&", "\x00")
    text = re.sub(r"&([A-Za-z@#$][A-Za-z0-9@#$]{0,7})\.?", repl, text)
    return text.replace("\x00", "&&")


# --------------------------------------------------------------------------- runtime
class Job:
    def __init__(self, jcl_path, overrides):
        self.jcl_path = Path(jcl_path)
        self.overrides = {k.upper(): v for k, v in overrides.items()}
        self.symbols = {"SYSUID": os.environ.get("USER", "JAMIE").upper()[:8]}
        self.proclibs = []
        self.steps_rc = {}      # "STEP" or "STEP.PROCSTEP" -> rc / "FLUSH"
        self.temp = {}          # &&NAME -> path
        self.msgs = []
        self.maxcc = 0
        self.jobname = "JOB"
        self.started = datetime.now()

    # -- logging
    def log(self, text):
        line = f"{datetime.now():%H.%M.%S} {self.jobname:<8} {text}"
        self.msgs.append(line)
        print(line)

    # -- datasets
    def resolve(self, dsn):
        dsn = dsn.upper()
        if dsn.startswith("&&"):
            return self.temp.setdefault(dsn, DATASETS / "tmp" / f"{self.jobname}.{dsn[2:]}")
        if dsn in LIBS:
            return LIBS[dsn]
        if "(" in dsn:
            base, member = dsn[:-1].split("(")
            return LIBS.get(base, DATASETS / base) / member
        return DATASETS / dsn

    # -- procs
    def find_proc(self, name):
        for lib in self.proclibs + ["PRQE.PROCLIB"]:
            p = self.resolve(lib) / f"{name}.prc"
            if p.exists():
                return p
        return None

    # -- COND evaluation
    @staticmethod
    def _test(code, op, rc):
        return {"GT": code > rc, "GE": code >= rc, "EQ": code == rc,
                "LT": code < rc, "LE": code <= rc, "NE": code != rc}[op]

    def bypass(self, cond):
        if not cond:
            return False
        parts = strip_parens(cond)
        tests = [strip_parens(p) for p in parts] if parts and parts[0].startswith("(") else [parts]
        for t in tests:
            if t[0] in ("EVEN", "ONLY"):
                continue
            code, op = int(t[0]), t[1].upper()
            if len(t) > 2:
                ref = t[2].upper()
                rc = self.steps_rc.get(ref)
                if rc is None or rc == "FLUSH":
                    continue
                if self._test(code, op, rc):
                    return True
            else:
                for rc in self.steps_rc.values():
                    if rc != "FLUSH" and self._test(code, op, rc):
                        return True
        return False

    # -- DD allocation
    def allocate(self, stepname, dds):
        alloc = {}
        for dd in dds:
            ddname, kw, instream = dd["name"], dd["kw"], dd["instream"]
            key = ddname or alloc.get("_last")
            if instream is not None:
                p = SYSOUT / self.jobname / f"{stepname}.{ddname}.instream"
                p.write_text("\n".join(instream) + "\n")
                alloc[ddname] = {"path": p, "disp": ("SHR", "KEEP", "KEEP")}
                continue
            if "DUMMY" in dd["pos"]:
                alloc[ddname] = {"path": Path("/dev/null"), "disp": ("SHR", "KEEP", "KEEP")}
                continue
            if "SYSOUT" in kw:
                p = SYSOUT / self.jobname / f"{stepname}.{ddname}.txt"
                alloc[ddname] = {"path": p, "disp": ("NEW", "KEEP", "KEEP"), "sysout": True}
                continue
            dsn = kw.get("DSN") or kw.get("DSNAME")
            if not dsn:
                raise JclError(f"{stepname}.{ddname}: no DSN")
            disp = strip_parens(kw.get("DISP", "NEW"))
            status = disp[0].upper() or "NEW"
            normal = (disp[1].upper() if len(disp) > 1 and disp[1] else
                      ("PASS" if dsn.startswith("&&") else ("DELETE" if status == "NEW" else "KEEP")))
            abnormal = disp[2].upper() if len(disp) > 2 else normal
            path = self.resolve(dsn)
            exists = path.exists()
            if status in ("SHR", "OLD") and not exists:
                raise JclError(f"IEF212I {self.jobname} {stepname} {ddname} - DATA SET NOT FOUND {dsn}")
            if status == "NEW" and exists and not dsn.startswith("&&"):
                raise JclError(f"IGD17101I DATA SET {dsn} NOT DEFINED BECAUSE DUPLICATE NAME EXISTS IN CATALOG ({stepname}.{ddname})")
            path.parent.mkdir(parents=True, exist_ok=True)
            if status in ("NEW", "MOD") and not exists:
                path.touch()
            alloc[ddname] = {"path": path, "disp": (status, normal, abnormal), "dsn": dsn}
        return alloc

    def dispose(self, alloc, abend):
        for dd in alloc.values():
            if dd.get("sysout") or str(dd["path"]) == "/dev/null":
                continue
            status, normal, abnormal = dd["disp"]
            action = abnormal if abend else normal
            if action == "DELETE" and dd["path"].exists() and dd["path"].is_file():
                dd["path"].unlink()
                self.log(f"IEF285I   {dd.get('dsn','')} DELETED")
            elif action in ("CATLG", "KEEP", "PASS"):
                pass

    # -- programs
    def run_program(self, stepname, pgm, parm, alloc):
        pgm = pgm.upper()
        if pgm == "IEFBR14":
            return 0
        if pgm in ("SORT", "ICEMAN", "DFSORT"):
            return self.util_sort(alloc)
        if pgm == "IEBGENER":
            src, dst = alloc["SYSUT1"]["path"], alloc["SYSUT2"]["path"]
            dst.parent.mkdir(parents=True, exist_ok=True)
            data = src.read_text() if src.exists() else ""
            with open(dst, "a") as f:
                f.write(data)
            if "SYSPRINT" in alloc:
                alloc["SYSPRINT"]["path"].write_text("IEB352I WARNING: OUTPUT RECFM/LRECL/BLKSIZE COPIED FROM INPUT\nPROCESSING ENDED AT EOD\n")
            return 0
        lib = alloc.get("STEPLIB", {}).get("path", LIBS["PRQE.LOADLIB"])
        exe = Path(lib) / pgm
        if not exe.exists():
            self.log(f"CSV003I REQUESTED MODULE {pgm} NOT FOUND")
            return "S806"
        env = dict(os.environ, COB_LS_FIXED="TRUE", COB_LS_NULLS="FALSE")
        for ddname, dd in alloc.items():
            env[f"DD_{ddname}"] = str(dd["path"])
        out = alloc.get("SYSOUT", {}).get("path") or (SYSOUT / self.jobname / f"{stepname}.SYSOUT.txt")
        out.parent.mkdir(parents=True, exist_ok=True)
        args = [str(exe)] + ([parm] if parm else [])
        with open(out, "a") as f:
            proc = subprocess.run(args, env=env, stdout=f, stderr=subprocess.STDOUT)
        if proc.returncode < 0:
            return "S0C4"
        return proc.returncode

    def util_sort(self, alloc):
        ctl = alloc["SYSIN"]["path"].read_text().upper()
        recs = [l.rstrip("\n") for l in open(alloc["SORTIN"]["path"])]
        msgs = []
        inc = re.search(r"INCLUDE\s+COND=\((\d+),(\d+),CH,(EQ|NE),C'([^']*)'\)", ctl)
        if inc:
            p, l, op, val = int(inc.group(1)), int(inc.group(2)), inc.group(3), inc.group(4)
            recs = [r for r in recs if (r[p-1:p-1+l] == val) == (op == "EQ")]
        m = re.search(r"SORT\s+FIELDS=\(([^)]*)\)", ctl)
        if not m:
            return 16
        f = m.group(1).split(",")
        keys = [(int(f[i]), int(f[i+1]), f[i+3]) for i in range(0, len(f), 4)]
        for pos, ln, order in reversed(keys):          # stable multi-key sort
            recs.sort(key=lambda r: r[pos-1:pos-1+ln], reverse=(order == "D"))
        if re.search(r"SUM\s+FIELDS=NONE", ctl):
            seen, uniq = set(), []
            for r in recs:
                k = tuple(r[p-1:p-1+l] for p, l, _ in keys)
                if k not in seen:
                    seen.add(k)
                    uniq.append(r)
            recs = uniq
        with open(alloc["SORTOUT"]["path"], "w") as fo:
            for r in recs:
                fo.write(r + "\n")
        msgs.append(f"ICE054I 0 RECORDS - IN: {len(recs)}, OUT: {len(recs)}")
        if "SYSOUT" in alloc:
            alloc["SYSOUT"]["path"].write_text("\n".join(msgs) + "\n")
        return 0

    # -- step execution
    def exec_step(self, stepname, procstep, pgm, kw, dds):
        label = f"{stepname}.{procstep}" if procstep else stepname
        display = f"{stepname:<8} {procstep or '':<8}"
        if self.bypass(kw.get("COND")):
            self.steps_rc[label] = "FLUSH"
            self.log(f"IEF202I {display} - STEP WAS NOT RUN BECAUSE OF CONDITION CODES")
            return
        alloc = self.allocate(label, dds)
        parm = kw.get("PARM", "").strip("'")
        rc = self.run_program(label, pgm, parm, alloc)
        abend = isinstance(rc, str)
        self.dispose(alloc, abend)
        self.steps_rc[label] = rc
        if abend:
            self.log(f"IEF450I {display} - ABEND={rc}")
            self.maxcc = max(self.maxcc, 16)
            self.abended = True
        else:
            self.log(f"IEF142I {display} - STEP WAS EXECUTED - COND CODE {rc:04d}")
            self.maxcc = max(self.maxcc, rc)

    def run(self):
        stmts = read_cards(self.jcl_path.read_text().splitlines())
        job = stmts[0]
        if job["op"] != "JOB":
            raise JclError("first statement must be JOB")
        self.jobname = job["name"]
        (SYSOUT / self.jobname).mkdir(parents=True, exist_ok=True)
        for f in (SYSOUT / self.jobname).glob("*"):
            f.unlink()
        self.abended = False
        self.log(f"$HASP373 {self.jobname} STARTED - INIT 1 - CLASS A")
        i = 0
        while i < len(stmts):
            s = stmts[i]
            if s["op"] == "JCLLIB":
                _, kw = parse_keywords(s["operands"])
                self.proclibs = strip_parens(kw["ORDER"])
            elif s["op"] == "SET":
                _, kw = parse_keywords(s["operands"])
                for k, v in kw.items():
                    self.symbols[k] = self.overrides.get(k, v)
            elif s["op"] == "EXEC":
                dds, j = [], i + 1
                while j < len(stmts) and stmts[j]["op"] == "DD":
                    dds.append(stmts[j])
                    j += 1
                self.run_exec(s, dds)
                i = j
                continue
            i += 1
        self.finish()

    def parse_dd(self, s, symbols):
        pos, kw = parse_keywords(substitute(s["operands"], symbols))
        return {"name": s["name"], "pos": pos, "kw": kw, "instream": s["instream"]}

    def run_exec(self, s, dds):
        if self.abended:
            self.log(f"IEF202I {s['name']:<8} - STEP WAS NOT RUN BECAUSE OF PRIOR ABEND")
            return
        pos, kw = parse_keywords(substitute(s["operands"], self.symbols))
        if "PGM" in kw:
            self.exec_step(s["name"], None, kw["PGM"], kw, [self.parse_dd(d, self.symbols) for d in dds])
            return
        procname = (pos[0] if pos else kw.get("PROC")).upper()
        path = self.find_proc(procname)
        if not path:
            raise JclError(f"IEFC612I PROCEDURE {procname} WAS NOT FOUND")
        self.log(f"IEFC001I PROCEDURE {procname} WAS EXPANDED USING SYSTEM LIBRARY {path.parent.name.upper()}")
        pstmts = read_cards(path.read_text().splitlines())
        _, defaults = parse_keywords(pstmts[0]["operands"])
        psyms = dict(self.symbols)
        psyms.update(defaults)
        exec_kw = {k: v for k, v in kw.items() if k not in ("COND", "PARM", "REGION", "TIME")}
        psyms.update(exec_kw)
        overrides = {d["name"].split(".")[1]: d for d in dds if "." in d["name"]}
        k = 1
        while k < len(pstmts):
            ps = pstmts[k]
            if ps["op"] == "EXEC":
                pdds, j = [], k + 1
                while j < len(pstmts) and pstmts[j]["op"] == "DD":
                    d = pstmts[j]
                    d = overrides.get(d["name"], d) if d["name"] in overrides else d
                    pdds.append(self.parse_dd({**d, "name": d["name"].split(".")[-1]}, psyms))
                    j += 1
                _, pkw = parse_keywords(substitute(ps["operands"], psyms))
                if "COND" in kw:
                    pkw["COND"] = kw["COND"]
                self.exec_step(s["name"], ps["name"], pkw["PGM"], pkw, pdds)
                k = j
                continue
            k += 1

    def finish(self):
        for p in self.temp.values():
            if p.exists():
                p.unlink()
        self.log(f"$HASP395 {self.jobname} ENDED - MAXCC={self.maxcc:04d}")
        out = SYSOUT / self.jobname
        (out / "JESMSGLG.txt").write_text("\n".join(self.msgs) + "\n")
        (out / "job.json").write_text(json.dumps({
            "job": self.jobname, "maxcc": self.maxcc,
            "steps": self.steps_rc, "symbols": self.symbols,
            "started": self.started.isoformat()}, indent=2))


def main():
    ap = argparse.ArgumentParser(description="Run z/OS-style JCL on Linux (Port Royal QE Lab)")
    ap.add_argument("jcl")
    ap.add_argument("--set", action="append", default=[], metavar="SYM=VALUE",
                    help="override a SET symbol, e.g. --set REL=2.1")
    a = ap.parse_args()
    overrides = dict(x.split("=", 1) for x in a.set)
    job = Job(a.jcl, overrides)
    try:
        job.run()
    except JclError as e:
        job.log(f"JCL ERROR: {e}")
        job.maxcc = 16
        job.finish()
    sys.exit(min(job.maxcc, 255))


if __name__ == "__main__":
    main()
