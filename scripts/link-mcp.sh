#!/usr/bin/env bash
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
REPO_ROOT="$(cd "${SCRIPT_DIR}/.." && pwd)"
BIN_PATH="${REPO_ROOT}/bin/vp-mcp-bridge"

usage() {
  cat <<'EOF'
Usage:
  ./scripts/link-mcp.sh [configure-client flags]

Builds the local Go MCP server binary into ./bin/vp-mcp-bridge and registers it
with Antigravity via:
  ./bin/vp-mcp-bridge configure-client --client antigravity [flags]

Common forwarded flags:
  --dry-run             Show planned status and JSON without modifying files
  --read-only           Configure server with --read-only to disable write tools
  --bridge-url <url>    Override loopback bridge URL (default: http://127.0.0.1:19876)
  --config-path <path>  Override default Antigravity MCP config file path
  -h, --help            Show this help message
EOF
}

for arg in "$@"; do
  case "${arg}" in
    -h|--help)
      usage
      exit 0
      ;;
  esac
done

if ! command -v go >/dev/null 2>&1; then
  echo "ERROR: 'go' is required to build vp-mcp-bridge but was not found in PATH." >&2
  exit 1
fi

echo "==> Building vp-mcp-bridge into ${BIN_PATH}..."
mkdir -p "${REPO_ROOT}/bin"
(
  cd "${REPO_ROOT}/mcp-server"
  go build -o "${BIN_PATH}" ./cmd/vp-mcp-bridge
)

echo "==> Configuring Antigravity MCP client..."
if [[ $# -gt 0 ]]; then
  "${BIN_PATH}" configure-client --client antigravity "$@"
else
  "${BIN_PATH}" configure-client --client antigravity
fi

echo ""
echo "Linked binary: ${BIN_PATH}"
echo "Reload MCP servers in Antigravity to pick up any configuration changes."
