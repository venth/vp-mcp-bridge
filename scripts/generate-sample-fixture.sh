#!/usr/bin/env bash
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
# shellcheck source=scripts/_vp-env.sh
source "${SCRIPT_DIR}/_vp-env.sh"

usage() {
  cat <<'EOF'
Usage:
  ./scripts/generate-sample-fixture.sh [output.vpp]

Generates a deterministic sample Visual Paradigm project fixture (default:
test-fixtures/sample.vpp) using Visual Paradigm's headless CLI and the deployed
vp-mcp-bridge plugin.

Environment variables (shell or .env.local):
  VP_HOME                   Visual Paradigm installation directory
  VP_JAVA_BIN               Bundled Java executable (auto-derived from VP_HOME if unset)
  VP_BIN_DIR                Visual Paradigm bin directory (auto-derived from VP_HOME if unset)
EOF
}

if [[ "${1:-}" == "-h" || "${1:-}" == "--help" ]]; then
  usage
  exit 0
fi

PROJECT_ROOT="${VP_REPO_ROOT}"

RAW_TARGET="${1:-${PROJECT_ROOT}/test-fixtures/sample.vpp}"
case "${RAW_TARGET}" in
  /*) TARGET="${RAW_TARGET}" ;;
  *) TARGET="${PWD}/${RAW_TARGET}" ;;
esac

build_vp_classpath() {
  local cp=".:../lib/vpplatform.jar:../lib/jniwrap.jar:../lib/winpack.jar:../ormlib/orm.jar:../ormlib/orm-core.jar"
  local i
  for i in $(seq -w 1 20); do
    cp="${cp}:../lib/lib${i}.jar"
  done
  printf '%s\n' "${cp}"
}

vp_require_home
vp_require_java_bin
vp_require_bin_dir

VP_CLASSPATH="$(build_vp_classpath)"

mkdir -p "$(dirname "${TARGET}")"

TMP_DIR="$(mktemp -d "${TMPDIR:-/tmp}/vp-mcp-fixture.XXXXXX")"
trap 'rm -rf "${TMP_DIR}"' EXIT

TMP_XML="${TMP_DIR}/blank.xml"
TMP_VPP="${TMP_DIR}/$(basename "${TARGET}")"

cat >"${TMP_XML}" <<'XML'
<?xml version="1.0" encoding="UTF-8"?>
<Project Name="vp-mcp-fixture" ExporterVersion="18.1"/>
XML

echo "Step 1/2: Bootstrapping empty .vpp project via com.vp.cmd.ImportXML -> ${TMP_VPP}"
(
  cd "${VP_BIN_DIR}"
  "${VP_JAVA_BIN}" \
    -Xms256m \
    -Xmx768m \
    -Djava.awt.headless=true \
    -Duser.name=vp-mcp \
    -cp "${VP_CLASSPATH}" \
    com.vp.cmd.ImportXML \
    -project "${TMP_VPP}" \
    -file "${TMP_XML}"
)

echo "Step 2/2: Generating sample fixture via com.vp.cmd.Plugin -> ${TMP_VPP}"
(
  cd "${VP_BIN_DIR}"
  "${VP_JAVA_BIN}" \
    -Xms256m \
    -Xmx768m \
    -Djava.awt.headless=true \
    -Duser.name=vp-mcp \
    -cp "${VP_CLASSPATH}" \
    com.vp.cmd.Plugin \
    -project "${TMP_VPP}" \
    -pluginid io.github.venth.vpmcp \
    -pluginargs "--generate-fixture=${TMP_VPP}"
)

if [[ ! -s "${TMP_VPP}" ]]; then
  echo "ERROR: Generated fixture file is missing or empty: ${TMP_VPP}" >&2
  exit 1
fi

mv -f "${TMP_VPP}" "${TARGET}"
echo "Sample fixture generated successfully: ${TARGET}"
