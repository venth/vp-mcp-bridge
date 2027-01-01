#!/usr/bin/env bash
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
REPO_ROOT="$(cd "${SCRIPT_DIR}/.." && pwd)"
CACHE_DIR="${REPO_ROOT}/.cache/omg-bpmn-xsd"
BASE_URL="https://www.omg.org/spec/BPMN/20100501"
XSD_FILES=(
  "BPMN20.xsd"
  "Semantic.xsd"
  "BPMNDI.xsd"
  "DC.xsd"
  "DI.xsd"
)

usage() {
  cat <<'EOF'
Usage:
  ./scripts/fetch-omg-bpmn-xsd.sh [--force]

Downloads the 5 official OMG BPMN 2.0 XML Schema files (BPMN20.xsd,
Semantic.xsd, BPMNDI.xsd, DC.xsd, DI.xsd) into .cache/omg-bpmn-xsd/ for
offline xmllint validation in the live golden BPMN test suite.

Options:
  --force       Re-download all files even if they already exist
  -h, --help    Show this help message
EOF
}

FORCE=0
while [[ $# -gt 0 ]]; do
  case "$1" in
    --force)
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

if ! command -v curl >/dev/null 2>&1; then
  echo "ERROR: curl is required to download OMG BPMN 2.0 XSD files." >&2
  exit 1
fi

mkdir -p "${CACHE_DIR}"

TMP_FILES=()
cleanup() {
  local f
  for f in "${TMP_FILES[@]+"${TMP_FILES[@]}"}"; do
    rm -f "${f}"
  done
}
trap cleanup EXIT
trap 'exit 130' INT
trap 'exit 143' TERM

downloaded=0
skipped=0

for file in "${XSD_FILES[@]}"; do
  dest="${CACHE_DIR}/${file}"
  if [[ "${FORCE}" -eq 0 && -s "${dest}" ]]; then
    skipped=$((skipped + 1))
    continue
  fi

  tmp="$(mktemp "${CACHE_DIR}/.${file}.tmp.XXXXXX")"
  TMP_FILES+=("${tmp}")

  url="${BASE_URL}/${file}"
  echo "Downloading ${url} -> ${dest}"
  curl -fsSL --connect-timeout 15 --max-time 60 "${url}" -o "${tmp}"

  if [[ ! -s "${tmp}" ]]; then
    echo "ERROR: Downloaded file is empty: ${url}" >&2
    exit 1
  fi

  mv -f "${tmp}" "${dest}"
  downloaded=$((downloaded + 1))
done

echo "OMG BPMN 2.0 XSD cache ready at ${CACHE_DIR} (downloaded=${downloaded}, skipped=${skipped})."
