#!/usr/bin/env bash
# =============================================================================
#  PORT ROYAL QE LAB - one command: install, build, run every suite, report
#  Backs TD posting R_1523016 - Quality Engineer I, Mainframe & API Testing
#
#  Usage:  bash run-lab.sh [--skip-install] [--tags "<cucumber tag expression>"]
#                          [--demo] [--headed] [--no-git]
#     --skip-install  do not apt-get / install Chrome (already set up)
#     --tags          run only part of the suite, e.g. --tags "@api"
#     --demo          after the run, start the API + green screen for you to try
#     --headed        show the Chrome window while Selenium drives the host screens
#     --no-git        do not create the local git repository / commit
#  Git identity: uses your git config; if none is set, LAB_GIT_NAME / LAB_GIT_EMAIL
# =============================================================================
set -uo pipefail
cd "$(dirname "$0")"
LAB="$(pwd)"
export PR_HOME="$LAB"

SKIP_INSTALL=0; TAGS=""; DEMO=0; HEADLESS=true; GIT=1
while [ $# -gt 0 ]; do
  case "$1" in
    --skip-install) SKIP_INSTALL=1 ;;
    --tags) TAGS="$2"; shift ;;
    --demo) DEMO=1 ;;
    --headed) HEADLESS=false ;;
    --no-git) GIT=0 ;;
    -h|--help) sed -n '2,15p' "$0"; exit 0 ;;
    *) echo "unknown option $1"; exit 2 ;;
  esac
  shift
done

G='\033[32m'; R='\033[31m'; Y='\033[33m'; B='\033[1;36m'; N='\033[0m'
step() { echo -e "\n${B}==> $*${N}"; }
ok()   { echo -e "    ${G}ok${N}  $*"; }
warn() { echo -e "    ${Y}!!${N}  $*"; }
die()  { echo -e "    ${R}XX${N}  $*"; exit 1; }

cat <<'BANNER'

   ____            _     ____                    _    ___  _____   _          _
  |  _ \ ___  _ __| |_  |  _ \ ___  _   _  __ _| |  / _ \| ____| | |    __ _| |__
  | |_) / _ \| '__| __| | |_) / _ \| | | |/ _` | | | | | |  _|   | |   / _` | '_ \
  |  __/ (_) | |  | |_  |  _ < (_) | |_| | (_| | | | |_| | |___  | |__| (_| | |_) |
  |_|   \___/|_|   \__| |_| \_\___/ \__, |\__,_|_|  \__\_\_____| |_____\__,_|_.__/
                                    |___/
  Mainframe (JCL / PROC / COBOL / copybooks / File-AID / IMS / DB2) + API + host UI test automation

BANNER

# ----------------------------------------------------------------------------- 1. prerequisites
step "1/8  Prerequisites"
if [ "$SKIP_INSTALL" -eq 0 ]; then
  if ! command -v apt-get >/dev/null; then die "this script expects Ubuntu / WSL2 Ubuntu (apt-get)"; fi
  SUDO=""; [ "$(id -u)" -ne 0 ] && SUDO="sudo"
  NEED=""
  command -v javac >/dev/null || NEED="$NEED openjdk-17-jdk"
  command -v mvn   >/dev/null || NEED="$NEED maven"
  command -v cobc  >/dev/null || NEED="$NEED gnucobol"
  command -v python3 >/dev/null || NEED="$NEED python3"
  command -v git   >/dev/null || NEED="$NEED git"
  command -v curl  >/dev/null || NEED="$NEED curl"
  if [ -n "$NEED" ]; then
    echo "    installing:$NEED  (you may be asked for your Linux password)"
    $SUDO apt-get update -qq && $SUDO DEBIAN_FRONTEND=noninteractive apt-get install -y -qq $NEED || die "apt-get install failed"
  fi
  if ! command -v google-chrome >/dev/null && ! command -v google-chrome-stable >/dev/null; then
    echo "    installing Google Chrome (Selenium host automation runs it headless)"
    TMPD=$(mktemp -d)
    curl -fsSL -o "$TMPD/chrome.deb" https://dl.google.com/linux/direct/google-chrome-stable_current_amd64.deb \
      && $SUDO DEBIAN_FRONTEND=noninteractive apt-get install -y -qq "$TMPD/chrome.deb" \
      || warn "Chrome install failed - the @host scenarios will fail; install Chrome and re-run"
    rm -rf "$TMPD"
  fi
fi
for t in javac mvn cobc python3; do command -v $t >/dev/null || die "$t not found (re-run without --skip-install)"; done
JAVAC_V=$(javac -version 2>&1 | grep -E '^javac ' | head -1)
JV=$(echo "$JAVAC_V" | awk '{print $2}' | cut -d. -f1)
[ "${JV:-0}" -ge 17 ] 2>/dev/null || die "JDK 17+ required (found: ${JAVAC_V:-none})"
ok "$JAVAC_V  |  $(mvn -v 2>/dev/null | head -1 | cut -c1-28)  |  $(cobc --version | head -1)"
ok "$(python3 --version)  |  $( (google-chrome --version || google-chrome-stable --version) 2>/dev/null || echo 'Chrome: not found')"

# ----------------------------------------------------------------------------- 2. host build
step "2/8  Compile COBOL ACCTUPD into the load library (GnuCOBOL, IBM dialect)"
mkdir -p host/loadlib host/datasets host/sysout
cobc -x -std=ibm -I host/copybooks -o host/loadlib/ACCTUPD host/cobol/ACCTUPD.cbl 2>&1 | grep -v FORTIFY_SOURCE | grep -v "location of the previous" || true
[ -x host/loadlib/ACCTUPD ] || die "COBOL compile failed"
ok "PRQE.LOADLIB(ACCTUPD) built from host/cobol/ACCTUPD.cbl with copybooks ACCTREC TRANREC TXNLOG ERRREC"

# ----------------------------------------------------------------------------- 3. smoke batch
step "3/8  Smoke run of job PRACCTD (JCL -> SORT -> PROC ACCTPROC -> COBOL -> IEBGENER)"
cp host/datasets/seed/ACCT.MASTER.dat  host/datasets/PRQE.TEST.ACCT.MASTER
cp host/datasets/seed/TRAN.DAILY.dat   host/datasets/PRQE.TEST.TRAN.DAILY
cp host/datasets/seed/CUST.PROFILE.dat host/datasets/PRQE.TEST.CUST.PROFILE
python3 host/tools/jclrun.py host/jcl/ACCTDLY.jcl | sed 's/^/    /'
RC=${PIPESTATUS[0]}
[ "$RC" -le 4 ] && ok "PRACCTD ended MAXCC=$(printf %04d $RC)" || die "PRACCTD ended MAXCC=$RC"
sed 's/^/    /' host/sysout/PRACCTD/STEP030.SYSUT2.txt

# ----------------------------------------------------------------------------- 4. git
step "4/8  Version control"
if [ "$GIT" -eq 1 ] && command -v git >/dev/null; then
  if [ ! -d .git ]; then git init -q -b main 2>/dev/null || { git init -q; git checkout -q -b main; }; fi
  git config user.name  >/dev/null || git config user.name  "${LAB_GIT_NAME:-Port Royal QE Lab}"
  git config user.email >/dev/null || git config user.email "${LAB_GIT_EMAIL:-qe-lab@localhost}"
  git add -A
  if git diff --cached --quiet; then ok "git: working tree already committed ($(git rev-list --count HEAD) commits)"
  else git commit -q -m "Port Royal QE Lab: mainframe + API test automation for TD R_1523016" && ok "git: committed ($(git rev-list --count HEAD) commits)"; fi
else
  warn "git step skipped"
fi

# ----------------------------------------------------------------------------- 5. test suites
step "5/8  Maven: unit tests (TDD) + Cucumber BDD suites (mainframe, DB2, IMS, API, virtualization, host UI, NFR)"
echo "    first run downloads the Maven dependencies (a few minutes); later runs are quick"
MVN_ARGS=(-B verify -DtestFailureIgnore=true -Dheadless="$HEADLESS")
[ -n "$TAGS" ] && MVN_ARGS+=("-Dcucumber.filter.tags=$TAGS")
rm -f java/target/cucumber*.json
mkdir -p target
( cd java && mvn "${MVN_ARGS[@]}" ) > target/maven.log 2>&1
MVN_RC=$?
grep -E "Tests run:|BUILD|ERROR\]" target/maven.log | tail -12 | sed 's/^/    /'
if [ "$MVN_RC" -ne 0 ]; then
  warn "Maven exited $MVN_RC - see target/maven.log (the checklist below shows what is affected)"
  if grep -q "COMPILATION ERROR" target/maven.log; then
    warn "compile error - send target/maven.log (the lines after 'COMPILATION ERROR') to get it fixed"
  fi
else
  ok "suites finished - Cucumber HTML report: java/target/cucumber-report.html"
fi

# ----------------------------------------------------------------------------- 6. LLM POC
step "6/8  LLM-assisted test design POC (Claude if ANTHROPIC_API_KEY is set, otherwise offline)"
python3 tools/llm_test_designer.py US-04 | sed 's/^/    /'

# ----------------------------------------------------------------------------- 7. reports
step "7/8  Traceability matrix and quality report"
python3 tools/rtm.py | sed 's/^/    /'

# ----------------------------------------------------------------------------- 8. checklist
step "8/8  Requirements checklist - TD R_1523016"
python3 tools/checklist.py
CHECK_RC=$?

echo
echo -e "${B}Reports${N}"
echo "    Cucumber report ........ java/target/cucumber-report.html"
echo "    Traceability matrix .... target/rtm.html   (target/rtm.csv)"
echo "    Quality report ......... target/quality-report.html"
echo "    Requirements checklist . target/requirements-checklist.md"
echo "    Defects (Jira import) .. java/target/defects/jira-import.csv"
echo "    Job logs ............... host/sysout/PRACCTD/JESMSGLG.txt"
if grep -qi microsoft /proc/version 2>/dev/null; then
  echo -e "    Open from Windows: ${Y}explorer.exe \"\$(wslpath -w $LAB/target)\"${N}"
fi
echo -e "\n    Publish:  cd $LAB && gh repo create port-royal-qe-lab --public --source . --push"

if [ "$DEMO" -eq 1 ]; then
  step "Demo servers (Ctrl+C to stop)"
  cp host/datasets/seed/ACCT.MASTER.dat host/datasets/PRQE.TEST.ACCT.MASTER
  cp host/datasets/seed/TRAN.DAILY.dat  host/datasets/PRQE.TEST.TRAN.DAILY
  cp host/datasets/seed/CUST.PROFILE.dat host/datasets/PRQE.TEST.CUST.PROFILE
  python3 host/tools/jclrun.py host/jcl/ACCTDLY.jcl >/dev/null
  echo "    green screen: http://localhost:8086   (QEUSER1 / PORT2026)"
  echo "    API:          curl -H 'Authorization: Bearer qe-teller-token' http://localhost:8085/api/v1/accounts/A000000001"
  cd java && mvn -q exec:java -Dexec.args="servers 8085 8086"
fi
exit $CHECK_RC
