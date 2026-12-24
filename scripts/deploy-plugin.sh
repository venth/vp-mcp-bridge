#!/usr/bin/env bash
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
# shellcheck source=scripts/_vp-env.sh
source "${SCRIPT_DIR}/_vp-env.sh"

usage() {
  cat <<'EOF'
Usage:
  ./scripts/deploy-plugin.sh [target-plugins-dir]

Copies plugin.xml and target/vp-mcp-bridge.jar into the Visual Paradigm user
plugins directory (defaults to VP_PLUGINS_DIR or the OS-standard plugins path).

Environment variables (shell or .env.local):
  VP_PLUGINS_DIR            Target Visual Paradigm plugins directory
  VP_E2E_BASE_URL           Bridge base URL printed in the post-deploy hint
EOF
}

if [[ "${1:-}" == "-h" || "${1:-}" == "--help" ]]; then
  usage
  exit 0
fi

PROJECT_ROOT="${VP_REPO_ROOT}"
PLUGIN_XML="${PROJECT_ROOT}/plugin.xml"
PLUGIN_JAR="${PROJECT_ROOT}/target/vp-mcp-bridge.jar"
PLUGIN_FOLDER_NAME="vp-mcp-bridge"

if [[ ! -f "${PLUGIN_XML}" ]]; then
  echo "ERROR: Missing file: ${PLUGIN_XML}" >&2
  exit 1
fi

if [[ ! -f "${PLUGIN_JAR}" ]]; then
  echo "ERROR: Missing built artifact: ${PLUGIN_JAR}" >&2
  echo "Run first: ./mvnw spotless:apply verify" >&2
  exit 1
fi

if [[ -n "${1:-}" ]]; then
  TARGET_PLUGINS_DIR="$1"
else
  vp_require_plugins_dir
  TARGET_PLUGINS_DIR="${VP_PLUGINS_DIR}"
fi

DEST_DIR="${TARGET_PLUGINS_DIR}/${PLUGIN_FOLDER_NAME}"

mkdir -p "${DEST_DIR}"
cp "${PLUGIN_XML}" "${DEST_DIR}/plugin.xml"
cp "${PLUGIN_JAR}" "${DEST_DIR}/vp-mcp-bridge.jar"

echo "Deployed VP MCP Bridge plugin to: ${DEST_DIR}"
echo "  - ${DEST_DIR}/plugin.xml"
echo "  - ${DEST_DIR}/vp-mcp-bridge.jar"
echo "Restart Visual Paradigm and verify with: curl -i ${VP_E2E_BASE_URL%/}/health"
