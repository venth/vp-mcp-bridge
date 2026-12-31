#!/usr/bin/env bash
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"

# Track whether caller explicitly provided derived overrides before sourcing _vp-env.sh
_CALLER_SET_JAVA_BIN="${VP_JAVA_BIN+1}"
_CALLER_SET_OPENAPI_JAR="${VP_OPENAPI_JAR+1}"

# shellcheck source=scripts/_vp-env.sh
source "${SCRIPT_DIR}/_vp-env.sh"

PROJECT_ROOT="${VP_REPO_ROOT}"
MCP_DIR="${PROJECT_ROOT}/mcp-server"
BIN_PATH="${PROJECT_ROOT}/bin/vp-mcp-bridge"

MODE="${VP_E2E_MODE:-live}"
PROJECT_PATH="${VP_E2E_PROJECT:-}"
BASE_URL="${VP_E2E_BASE_URL}"
VP_APP_OVERRIDE=""
SKIP_IF_OFFLINE="${VP_E2E_SKIP_IF_OFFLINE:-0}"
ALLOW_WRITE="${VP_E2E_ALLOW_WRITE:-0}"

usage() {
  cat <<'EOF'
Usage:
  ./scripts/run-e2e.sh [options]

Options:
  --live                       Run against a running Visual Paradigm GUI instance (default).
  --headless [project.vpp]     Run against Visual Paradigm CLI in headless mode using a temporary copy of [project.vpp] (default: test-fixtures/sample.vpp).
  --url <base-url>             Override VP bridge URL in live mode (default: http://127.0.0.1:19876).
  --vp-app <path>              Path to Visual Paradigm installation directory (alias for VP_HOME in headless mode).
  --skip-if-offline            Skip live tests instead of failing if the VP bridge is offline.
  --allow-write                Allow write E2E tests in live mode (sets VP_E2E_ALLOW_WRITE=1).
  -h, --help                   Show this help message.
EOF
}

while [[ $# -gt 0 ]]; do
  case "$1" in
    --live)
      MODE="live"
      shift
      ;;
    --headless)
      MODE="headless"
      if [[ $# -ge 2 && "$2" != -* ]]; then
        PROJECT_PATH="$2"
        shift 2
      else
        shift
      fi
      ;;
    --url)
      if [[ $# -lt 2 ]]; then
        echo "ERROR: --url requires a URL argument." >&2
        exit 1
      fi
      BASE_URL="$2"
      shift 2
      ;;
    --vp-app)
      if [[ $# -lt 2 ]]; then
        echo "ERROR: --vp-app requires a path argument." >&2
        exit 1
      fi
      VP_APP_OVERRIDE="$2"
      shift 2
      ;;
    --skip-if-offline)
      SKIP_IF_OFFLINE="1"
      shift
      ;;
    --allow-write)
      ALLOW_WRITE="1"
      shift
      ;;
    -h|--help)
      usage
      exit 0
      ;;
    *)
      echo "ERROR: Unknown argument: $1" >&2
      usage >&2
      exit 1
      ;;
  esac
done

if [[ -n "${VP_APP_OVERRIDE}" ]]; then
  VP_HOME="${VP_APP_OVERRIDE}"
  if [[ -z "${_CALLER_SET_JAVA_BIN}" ]]; then
    VP_JAVA_BIN=""
  fi
  if [[ -z "${_CALLER_SET_OPENAPI_JAR}" ]]; then
    VP_OPENAPI_JAR=""
  fi
  vp_resolve_derived_paths
fi

if [[ "${MODE}" == "headless" && -z "${PROJECT_PATH}" ]]; then
  PROJECT_PATH="${PROJECT_ROOT}/test-fixtures/sample.vpp"
fi

if [[ "${MODE}" == "headless" && -z "${VP_E2E_PLUGIN_JAR:-}" ]]; then
  (
    cd "${PROJECT_ROOT}"
    ./mvnw -B -q package -DskipTests
  )
fi

mkdir -p "${PROJECT_ROOT}/bin"
(
  cd "${MCP_DIR}"
  go build -o "${BIN_PATH}" ./cmd/vp-mcp-bridge
)

export VP_E2E_MODE="${MODE}"
export VP_E2E_BIN="${BIN_PATH}"
export VP_E2E_BASE_URL="${BASE_URL}"
export VP_E2E_SKIP_IF_OFFLINE="${SKIP_IF_OFFLINE}"
export VP_E2E_ALLOW_WRITE="${ALLOW_WRITE}"

if [[ -n "${PROJECT_PATH}" ]]; then
  case "${PROJECT_PATH}" in
    /*) ;;
    *) PROJECT_PATH="${PWD}/${PROJECT_PATH}" ;;
  esac
  export VP_E2E_PROJECT="${PROJECT_PATH}"
fi

if [[ -n "${VP_HOME:-}" ]]; then
  export VP_HOME
  export VP_E2E_VP_APP="${VP_HOME}"
fi
if [[ -n "${VP_JAVA_BIN:-}" ]]; then
  export VP_JAVA_BIN
fi
if [[ -n "${VP_OPENAPI_JAR:-}" ]]; then
  export VP_OPENAPI_JAR
fi

cd "${MCP_DIR}"
exec go test -v -count=1 -tags=e2e ./e2e/...
