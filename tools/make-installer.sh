#!/usr/bin/env bash
# Rebuilds port-royal-qe-lab.sh: a single self-executing file that carries the whole lab.
set -euo pipefail
cd "$(dirname "$0")/.."
OUT="${1:-port-royal-qe-lab.sh}"
PAYLOAD=$(mktemp)
tar -czf "$PAYLOAD" --exclude=.git --exclude=./target --exclude=./java/target --exclude=./host/sysout \
    --exclude='./host/datasets/PRQE.*' --exclude=./host/datasets/tmp --exclude=./host/loadlib/ACCTUPD \
    --exclude="./$OUT" --exclude='./*.sh.tmp' .
cat > "$OUT" <<'HEADER'
#!/usr/bin/env bash
# =============================================================================
#  PORT ROYAL QE LAB - self-executing file
#  Mainframe & API test automation lab for TD R_1523016 (Quality Engineer I)
#
#  bash port-royal-qe-lab.sh                 unpack to ~/port-royal-qe-lab and run everything
#  bash port-royal-qe-lab.sh --dest DIR      unpack somewhere else
#  bash port-royal-qe-lab.sh --extract-only  just unpack
#  any other options are passed to run-lab.sh (--tags "@api", --headed, --demo, --skip-install)
# =============================================================================
set -euo pipefail
DEST="${PORT_ROYAL_HOME:-$HOME/port-royal-qe-lab}"
EXTRACT_ONLY=0
ARGS=()
while [ $# -gt 0 ]; do
  case "$1" in
    --dest) DEST="$2"; shift ;;
    --extract-only) EXTRACT_ONLY=1 ;;
    *) ARGS+=("$1") ;;
  esac
  shift
done
mkdir -p "$DEST"
LINE=$(awk '/^__PORT_ROYAL_PAYLOAD__$/ {print NR + 1; exit 0}' "$0")
echo "Unpacking Port Royal QE Lab into $DEST ..."
tail -n +"$LINE" "$0" | tr -d '\r' | base64 -d | tar -xzf - -C "$DEST"
chmod +x "$DEST"/run-lab.sh "$DEST"/host/tools/*.py "$DEST"/tools/*.py "$DEST"/tools/*.sh 2>/dev/null || true
if [ "$EXTRACT_ONLY" -eq 1 ]; then echo "Done. Run: bash $DEST/run-lab.sh"; exit 0; fi
exec bash "$DEST/run-lab.sh" "${ARGS[@]+"${ARGS[@]}"}"
__PORT_ROYAL_PAYLOAD__
HEADER
base64 -w 76 "$PAYLOAD" >> "$OUT"
chmod +x "$OUT"
rm -f "$PAYLOAD"
echo "built $OUT ($(du -h "$OUT" | cut -f1))"
