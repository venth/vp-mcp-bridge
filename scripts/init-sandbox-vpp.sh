#!/usr/bin/env bash
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
# shellcheck source=scripts/_vp-env.sh
source "${SCRIPT_DIR}/_vp-env.sh"

usage() {
  cat <<'EOF'
Usage:
  ./scripts/init-sandbox-vpp.sh [output_path] [--force]

Creates an empty Visual Paradigm project marked with `vp-mcp-bridge:sandbox`
in its project properties description (default output: .cache/sandbox.vpp).
Uses an isolated temporary `-Duser.home` so the live Visual Paradigm Desktop
plugin directory and workspace are never modified.

Options:
  --force       Overwrite an existing output file (refused by default)
  -h, --help    Show this help message

Environment variables (shell or .env.local):
  VP_HOME             Visual Paradigm installation directory
  VP_JAVA_BIN         Bundled Java executable (auto-derived from VP_HOME if unset)
  VP_BIN_DIR          Visual Paradigm bin directory (auto-derived from VP_HOME if unset)
  VP_E2E_PLUGIN_JAR   Optional override path to built vp-mcp-bridge.jar
  VP_E2E_PLUGIN_XML   Optional override path to plugin.xml
EOF
}

FORCE=0
RAW_TARGET=""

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
    -*)
      echo "ERROR: Unknown option: $1" >&2
      usage >&2
      exit 1
      ;;
    *)
      if [[ -n "${RAW_TARGET}" ]]; then
        echo "ERROR: Unexpected extra argument: $1" >&2
        usage >&2
        exit 1
      fi
      RAW_TARGET="$1"
      shift
      ;;
  esac
done

PROJECT_ROOT="${VP_REPO_ROOT}"

if [[ -z "${RAW_TARGET}" ]]; then
  TARGET="${PROJECT_ROOT}/.cache/sandbox.vpp"
else
  case "${RAW_TARGET}" in
    /*) TARGET="${RAW_TARGET}" ;;
    *) TARGET="${PWD}/${RAW_TARGET}" ;;
  esac
fi

if [[ -e "${TARGET}" && "${FORCE}" -ne 1 ]]; then
  echo "ERROR: Refusing to overwrite existing file: ${TARGET}" >&2
  echo "Pass --force to replace it." >&2
  exit 1
fi

build_vp_classpath() {
  local cp=".:../lib/vpplatform.jar:../lib/jniwrap.jar:../lib/winpack.jar:../ormlib/orm.jar:../ormlib/orm-core.jar"
  local i
  for i in $(seq -w 1 20); do
    cp="${cp}:../lib/lib${i}.jar"
  done
  printf '%s\n' "${cp}"
}

stage_isolated_vp_home() {
  local temp_home="$1"
  local plugin_jar="$2"
  local plugin_xml="$3"
  local os_name
  os_name="$(uname -s)"

  local temp_vp_dir real_vp_dir
  case "${os_name}" in
    Darwin)
      temp_vp_dir="${temp_home}/Library/Application Support/VisualParadigm"
      real_vp_dir="${HOME}/Library/Application Support/VisualParadigm"
      ;;
    Linux)
      temp_vp_dir="${temp_home}/.config/VisualParadigm"
      real_vp_dir="${XDG_CONFIG_HOME:-${HOME}/.config}/VisualParadigm"
      ;;
    *)
      echo "ERROR: Unsupported OS for isolated VP home staging: ${os_name}" >&2
      return 1
      ;;
  esac

  local staged_plugin_dir="${temp_vp_dir}/plugins/vp-mcp-bridge"
  mkdir -p "${staged_plugin_dir}"
  cp "${plugin_xml}" "${staged_plugin_dir}/plugin.xml"
  cp "${plugin_jar}" "${staged_plugin_dir}/vp-mcp-bridge.jar"

  if [[ -d "${real_vp_dir}" ]]; then
    local entry name
    shopt -s nullglob dotglob
    for entry in "${real_vp_dir}"/*; do
      name="$(basename "${entry}")"
      case "${name}" in
        plugins|ws|vp.log|tmp|browser-logs)
          continue
          ;;
      esac
      ln -s "${entry}" "${temp_vp_dir}/${name}"
    done
    shopt -u nullglob dotglob
  fi
}

vp_require_home
vp_require_java_bin
vp_require_bin_dir

PLUGIN_JAR="${VP_E2E_PLUGIN_JAR:-${PROJECT_ROOT}/target/vp-mcp-bridge.jar}"
PLUGIN_XML="${VP_E2E_PLUGIN_XML:-${PROJECT_ROOT}/plugin.xml}"

if [[ -z "${VP_E2E_PLUGIN_JAR:-}" ]]; then
  echo "Building vp-mcp-bridge plugin JAR..."
  (
    cd "${PROJECT_ROOT}"
    ./mvnw -B -q package -DskipTests
  )
fi

if [[ ! -f "${PLUGIN_JAR}" ]]; then
  echo "ERROR: Missing plugin JAR at ${PLUGIN_JAR}" >&2
  exit 1
fi
if [[ ! -f "${PLUGIN_XML}" ]]; then
  echo "ERROR: Missing plugin.xml at ${PLUGIN_XML}" >&2
  exit 1
fi

VP_CLASSPATH="$(build_vp_classpath)"
mkdir -p "$(dirname "${TARGET}")"

TMP_DIR="$(mktemp -d "${TMPDIR:-/tmp}/vp-mcp-sandbox.XXXXXX")"
trap 'rm -rf "${TMP_DIR}"' EXIT

TMP_HOME="${TMP_DIR}/vp-user-home"
mkdir -p "${TMP_HOME}"
stage_isolated_vp_home "${TMP_HOME}" "${PLUGIN_JAR}" "${PLUGIN_XML}"

TMP_XML="${TMP_DIR}/blank.xml"
TMP_VPP="${TMP_DIR}/sandbox.vpp"

cat >"${TMP_XML}" <<'XML'
<?xml version="1.0" encoding="UTF-8"?>
<Project Name="vp-mcp-sandbox" ExporterVersion="18.1"/>
XML

EXTRA_ENV=()
if [[ "$(uname -s)" == "Linux" ]]; then
  EXTRA_ENV+=("XDG_CONFIG_HOME=${TMP_HOME}/.config")
fi

echo "Step 1/2: Bootstrapping empty .vpp project via com.vp.cmd.ImportXML -> ${TMP_VPP}"
(
  cd "${VP_BIN_DIR}"
  env ${EXTRA_ENV[@]+"${EXTRA_ENV[@]}"} "${VP_JAVA_BIN}" \
    -Xms256m \
    -Xmx768m \
    -Djava.awt.headless=true \
    -Duser.name=vp-mcp \
    -Duser.home="${TMP_HOME}" \
    -Dvp.bridge.cliOnly=true \
    -cp "${VP_CLASSPATH}" \
    com.vp.cmd.ImportXML \
    -project "${TMP_VPP}" \
    -file "${TMP_XML}"
)

echo "Step 2/2: Marking project as vp-mcp-bridge:sandbox via com.vp.cmd.Plugin -> ${TMP_VPP}"
(
  cd "${VP_BIN_DIR}"
  env ${EXTRA_ENV[@]+"${EXTRA_ENV[@]}"} "${VP_JAVA_BIN}" \
    -Xms256m \
    -Xmx768m \
    -Djava.awt.headless=true \
    -Duser.name=vp-mcp \
    -Duser.home="${TMP_HOME}" \
    -Dvp.bridge.cliOnly=true \
    -cp "${VP_CLASSPATH}" \
    com.vp.cmd.Plugin \
    -project "${TMP_VPP}" \
    -pluginid io.github.venth.vpmcp \
    -pluginargs "--init-sandbox"
)

if [[ ! -s "${TMP_VPP}" ]]; then
  echo "ERROR: Generated sandbox project file is missing or empty: ${TMP_VPP}" >&2
  exit 1
fi

mv -f "${TMP_VPP}" "${TARGET}"

cat <<EOF

Sandbox project initialized successfully:
  ${TARGET}

Next steps:
  1. Open ${TARGET} in Visual Paradigm Desktop (verify GET /health reports "sandbox": true).
  2. Run the live golden + regression suite (self-cleaning by default):
       (cd mcp-server && go test -tags=live -v ./e2e/...)
  3. Keep generated diagrams in Visual Paradigm Desktop for visual inspection:
       (cd mcp-server && VP_LIVE_KEEP=1 go test -tags=live -v ./e2e/...)
EOF
