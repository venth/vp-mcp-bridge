#!/usr/bin/env bash
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
# shellcheck source=scripts/_vp-env.sh
source "${SCRIPT_DIR}/_vp-env.sh"

INDEX_DIR="${VP_API_INDEX_DIR}"
FORCE=0
BATCH_SIZE="${VP_API_INDEX_BATCH_SIZE:-250}"

usage() {
  cat <<'EOF'
Usage:
  ./scripts/build-vp-api-index.sh [--force]

Generates a local, searchable public API index from Visual Paradigm's openapi.jar
into .vp-api-index/ (overridable via VP_API_INDEX_DIR):
  - META.txt            SHA-256 hash of openapi.jar and build metadata
  - classes.txt         Sorted list of public FQCNs
  - api-signatures.txt  Public type declarations and signatures from javap -public
  - api-flat.txt        Single-line "<FQCN> | <signature>" index for fast rg/grep

Environment variables (shell or .env.local):
  VP_HOME                   Visual Paradigm installation directory
  VP_OPENAPI_JAR            Path to openapi.jar (auto-derived from VP_HOME if unset)
  VP_API_INDEX_DIR          Target index directory (default: .vp-api-index)
  VP_API_INDEX_BATCH_SIZE   Number of classes per javap invocation (default: 250)

Options:
  -f, --force               Force index rebuild even if the SHA-256 hash is unchanged
  -h, --help                Show this help message
EOF
}

while [[ $# -gt 0 ]]; do
  case "$1" in
    -f|--force)
      FORCE=1
      shift
      ;;
    -h|--help)
      usage
      exit 0
      ;;
    *)
      echo "ERROR: Unknown option: $1" >&2
      usage >&2
      exit 1
      ;;
  esac
done

compute_sha256() {
  local file="$1"
  if command -v shasum >/dev/null 2>&1; then
    shasum -a 256 "$file" | awk '{print $1}'
  elif command -v sha256sum >/dev/null 2>&1; then
    sha256sum "$file" | awk '{print $1}'
  else
    python3 - "$file" <<'PY'
import hashlib, sys
h = hashlib.sha256()
with open(sys.argv[1], "rb") as f:
    for chunk in iter(lambda: f.read(1024 * 1024), b""):
        h.update(chunk)
print(h.hexdigest())
PY
  fi
}

for tool in jar javap xargs python3; do
  if ! command -v "$tool" >/dev/null 2>&1; then
    echo "ERROR: Required tool not found in PATH: $tool" >&2
    exit 1
  fi
done

vp_require_openapi_jar
OPENAPI_JAR="${VP_OPENAPI_JAR}"
JAR_SHA256="$(compute_sha256 "$OPENAPI_JAR")"

META_FILE="$INDEX_DIR/META.txt"
CLASSES_FILE="$INDEX_DIR/classes.txt"
SIGNATURES_FILE="$INDEX_DIR/api-signatures.txt"
FLAT_FILE="$INDEX_DIR/api-flat.txt"

if [[ "$FORCE" -eq 0 \
  && -f "$META_FILE" \
  && -f "$CLASSES_FILE" \
  && -f "$SIGNATURES_FILE" \
  && -f "$FLAT_FILE" ]]; then
  EXISTING_SHA256="$(awk -F= '$1 == "sha256" {print $2; exit}' "$META_FILE" || true)"
  if [[ "$EXISTING_SHA256" == "$JAR_SHA256" ]]; then
    TYPE_COUNT="$(wc -l < "$CLASSES_FILE" | tr -d ' ')"
    echo "VP Open API index is up to date ($INDEX_DIR, $TYPE_COUNT types, SHA-256: ${JAR_SHA256:0:12}...). Use --force to rebuild."
    exit 0
  fi
fi

START_NS="$(python3 -c 'import time; print(time.monotonic_ns())')"

mkdir -p "$INDEX_DIR"
TMP_DIR="$(mktemp -d "${INDEX_DIR}/.tmp.XXXXXX")"
cleanup() {
  rm -rf "$TMP_DIR"
}
trap cleanup EXIT

RAW_CLASSES="$TMP_DIR/raw-classes.txt"
RAW_JAVAP="$TMP_DIR/raw-javap.txt"
OUT_CLASSES="$TMP_DIR/classes.txt"
OUT_SIGNATURES="$TMP_DIR/api-signatures.txt"
OUT_FLAT="$TMP_DIR/api-flat.txt"
OUT_META="$TMP_DIR/META.txt"

# List all non-anonymous classes from openapi.jar
jar tf "$OPENAPI_JAR" \
  | grep '\.class$' \
  | grep -v -E '\$[0-9]+' \
  | grep -v 'module-info\.class$' \
  | grep -v 'package-info\.class$' \
  | sed -e 's/\.class$//' -e 's/\//./g' \
  | LC_ALL=C sort -u > "$RAW_CLASSES"

# Batch javap invocations to avoid spawning a JVM per class
xargs -n "$BATCH_SIZE" javap -public -cp "$OPENAPI_JAR" < "$RAW_CLASSES" > "$RAW_JAVAP"

# Parse javap output into classes.txt, api-signatures.txt, and api-flat.txt
python3 - "$RAW_JAVAP" "$OUT_CLASSES" "$OUT_SIGNATURES" "$OUT_FLAT" <<'PY'
import re
import sys

raw_javap_path, classes_path, signatures_path, flat_path = sys.argv[1:5]

HEADER_RE = re.compile(
    r"^public\s+(?:(?:abstract|final|static|sealed|non-sealed)\s+)*"
    r"(?:@interface|interface|class|enum|record)\s+([^\s<{]+)"
)

classes = []
seen_classes = set()

with open(raw_javap_path, "r", encoding="utf-8", errors="replace") as fin, \
     open(signatures_path, "w", encoding="utf-8") as fsig, \
     open(flat_path, "w", encoding="utf-8") as fflat:
    current_fqcn = None
    in_public_block = False

    for raw_line in fin:
        line = raw_line.rstrip("\r\n")
        if not line or line.startswith("Compiled from "):
            continue

        if not in_public_block:
            match = HEADER_RE.match(line)
            if match:
                fqcn = match.group(1)
                current_fqcn = fqcn
                in_public_block = True
                if fqcn not in seen_classes:
                    seen_classes.add(fqcn)
                    classes.append(fqcn)
                fsig.write(line + "\n")
                header_clean = line[:-1].rstrip() if line.endswith("{") else line
                fflat.write(f"{fqcn} | {header_clean}\n")
            continue

        if line == "}":
            fsig.write("}\n\n")
            in_public_block = False
            current_fqcn = None
            continue

        fsig.write(line + "\n")
        member = line.strip()
        if member:
            fflat.write(f"{current_fqcn} | {member}\n")

classes.sort()
with open(classes_path, "w", encoding="utf-8") as fcls:
    for fqcn in classes:
        fcls.write(fqcn + "\n")
PY

TYPE_COUNT="$(wc -l < "$OUT_CLASSES" | tr -d ' ')"
GENERATED_AT="$(date -u +"%Y-%m-%dT%H:%M:%SZ")"

cat > "$OUT_META" <<EOF
sha256=$JAR_SHA256
generated_at=$GENERATED_AT
public_types=$TYPE_COUNT
EOF

mv "$OUT_CLASSES" "$CLASSES_FILE"
mv "$OUT_SIGNATURES" "$SIGNATURES_FILE"
mv "$OUT_FLAT" "$FLAT_FILE"
mv "$OUT_META" "$META_FILE"
rm -rf "$TMP_DIR"

END_NS="$(python3 -c 'import time; print(time.monotonic_ns())')"
ELAPSED_SEC="$(python3 -c "print(f'{($END_NS - $START_NS) / 1e9:.2f}')")"

SIZE_CLASSES="$(du -h "$CLASSES_FILE" | awk '{print $1}')"
SIZE_SIGS="$(du -h "$SIGNATURES_FILE" | awk '{print $1}')"
SIZE_FLAT="$(du -h "$FLAT_FILE" | awk '{print $1}')"
SIZE_TOTAL="$(du -sh "$INDEX_DIR" | awk '{print $1}')"

echo "Built VP Open API index in $INDEX_DIR (${ELAPSED_SEC}s):"
echo "  - public types:       $TYPE_COUNT"
echo "  - classes.txt:        $SIZE_CLASSES"
echo "  - api-signatures.txt: $SIZE_SIGS"
echo "  - api-flat.txt:       $SIZE_FLAT"
echo "  - total size:         $SIZE_TOTAL"
