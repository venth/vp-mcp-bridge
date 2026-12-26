#!/usr/bin/env bash
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
# shellcheck source=scripts/_vp-env.sh
source "${SCRIPT_DIR}/_vp-env.sh"

PROJECT_ROOT="${VP_REPO_ROOT}"
TAP_REPO_SLUG="venth/homebrew-tap"
TAP_REPO_URL="https://github.com/${TAP_REPO_SLUG}.git"

TAG=""
DRY_RUN=false
SKIP_TESTS=false
TAP_DIR=""

usage() {
  cat <<'EOF'
Usage:
  ./scripts/publish-release.sh <vX.Y.Z> [--dry-run] [--skip-tests] [--tap-dir <path>]

Runs release pre-flight checks and quality gates, packages release artifacts via
./scripts/package-release.sh, validates the rendered Homebrew formula with
Portable Ruby, tags and creates the GitHub Release, and updates the Homebrew tap.

Options:
  --dry-run         Validate everything safely without tagging, pushing, releasing,
                    or modifying any tap directory (relaxes branch/sync/tag/gh checks
                    to [DRY-RUN WARN] so dry-run works on feature branches)
  --skip-tests      Skip Maven, Go, and Bash quality gates before packaging
  --tap-dir <path>  Use an existing local clone of venth/homebrew-tap instead of
                    cloning into a temporary directory
  -h, --help        Show this help message
EOF
}

while [[ $# -gt 0 ]]; do
  case "$1" in
    --dry-run)
      DRY_RUN=true
      shift
      ;;
    --skip-tests)
      SKIP_TESTS=true
      shift
      ;;
    --tap-dir)
      if [[ $# -lt 2 ]]; then
        echo "ERROR: --tap-dir requires an argument." >&2
        exit 1
      fi
      TAP_DIR="$2"
      shift 2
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
      if [[ -n "${TAG}" ]]; then
        echo "ERROR: Unexpected extra positional argument: $1 (tag already set to ${TAG})" >&2
        usage >&2
        exit 1
      fi
      TAG="$1"
      shift
      ;;
  esac
done

if [[ -z "${TAG}" ]]; then
  echo "ERROR: Release tag <vX.Y.Z> is required." >&2
  usage >&2
  exit 1
fi

if [[ ! "${TAG}" =~ ^v[0-9]+\.[0-9]+\.[0-9]+$ ]]; then
  echo "ERROR: Invalid release tag format '${TAG}'; expected strict semver vX.Y.Z (e.g. v0.4.1)." >&2
  exit 1
fi

VERSION="${TAG#v}"

preflight_warn_or_fail() {
  local msg="$1"
  if [[ "${DRY_RUN}" == "true" ]]; then
    echo "[DRY-RUN WARN] ${msg}"
  else
    echo "ERROR: ${msg}" >&2
    exit 1
  fi
}

read_pom_version() {
  awk '
    /<parent>/ { in_parent=1 }
    /<\/parent>/ { in_parent=0 }
    !in_parent && /<version>[^<]+<\/version>/ {
      line=$0
      sub(/.*<version>/, "", line)
      sub(/<\/version>.*/, "", line)
      print line
      exit
    }
  ' "${PROJECT_ROOT}/pom.xml"
}

read_plugin_xml_version() {
  awk '
    /<plugin([[:space:]>]|$)/ { in_plugin=1 }
    in_plugin && match($0, /version="[^"]+"/) {
      print substr($0, RSTART + 9, RLENGTH - 10)
      exit
    }
    in_plugin && />/ { exit }
  ' "${PROJECT_ROOT}/plugin.xml"
}

read_go_version() {
  awk -F'"' '/^[[:space:]]*var[[:space:]]+version[[:space:]]*=[[:space:]]*"[^"]+"/ { print $2; exit }' \
    "${PROJECT_ROOT}/mcp-server/cmd/vp-mcp-bridge/main.go"
}

ruby_supports_squiggly_heredoc() {
  local candidate="$1"
  [[ -x "${candidate}" ]] || return 1
  "${candidate}" --disable-gems -c -e $'sample = <<~EOS\n  ok\nEOS' >/dev/null 2>&1
}

resolve_portable_ruby() {
  local brew_repo brew_ruby
  if command -v brew >/dev/null 2>&1; then
    brew_repo="$(brew --repository 2>/dev/null || true)"
    if [[ -n "${brew_repo}" ]]; then
      brew_ruby="${brew_repo}/Library/Homebrew/vendor/portable-ruby/current/bin/ruby"
      if ruby_supports_squiggly_heredoc "${brew_ruby}"; then
        printf '%s' "${brew_ruby}"
        return 0
      fi
    fi
  fi

  if ruby_supports_squiggly_heredoc "/usr/bin/ruby"; then
    printf '%s' "/usr/bin/ruby"
    return 0
  fi

  echo "ERROR: Could not locate Homebrew Portable Ruby or /usr/bin/ruby supporting <<~EOS heredocs." >&2
  return 1
}

echo "==> Running pre-flight checks for ${TAG} (dry-run=${DRY_RUN})..."

# 1. Version parity across pom.xml, plugin.xml, and Go CLI
POM_VERSION="$(read_pom_version)"
PLUGIN_XML_VERSION="$(read_plugin_xml_version)"
GO_VERSION="$(read_go_version)"

if [[ -z "${POM_VERSION}" || -z "${PLUGIN_XML_VERSION}" || -z "${GO_VERSION}" ]]; then
  echo "ERROR: Could not read active version from pom.xml (${POM_VERSION:-missing}), plugin.xml (${PLUGIN_XML_VERSION:-missing}), or main.go (${GO_VERSION:-missing})." >&2
  exit 1
fi
if [[ "${VERSION}" != "${POM_VERSION}" ]]; then
  echo "ERROR: Version mismatch: tag ${TAG} (${VERSION}) differs from pom.xml <version>${POM_VERSION}</version>." >&2
  exit 1
fi
if [[ "${VERSION}" != "${PLUGIN_XML_VERSION}" ]]; then
  echo "ERROR: Version mismatch: tag ${TAG} (${VERSION}) differs from plugin.xml version=\"${PLUGIN_XML_VERSION}\"." >&2
  exit 1
fi
if [[ "${VERSION}" != "${GO_VERSION}" ]]; then
  echo "ERROR: Version mismatch: tag ${TAG} (${VERSION}) differs from main.go version=\"${GO_VERSION}\"." >&2
  exit 1
fi
echo "[OK]   Version parity: ${VERSION} (pom.xml, plugin.xml, main.go)"

# 2. Clean git working tree
if [[ -n "$(git -C "${PROJECT_ROOT}" status --porcelain)" ]]; then
  preflight_warn_or_fail "Git working tree is not clean. Commit or stash changes before releasing."
else
  echo "[OK]   Git working tree is clean"
fi

# 3. Current branch is main
CURRENT_BRANCH="$(git -C "${PROJECT_ROOT}" rev-parse --abbrev-ref HEAD)"
if [[ "${CURRENT_BRANCH}" != "main" ]]; then
  preflight_warn_or_fail "Current branch is '${CURRENT_BRANCH}', expected 'main'."
else
  echo "[OK]   Current branch is main"
fi

# 4. Sync with origin/main
if [[ "${DRY_RUN}" == "true" ]]; then
  git -C "${PROJECT_ROOT}" fetch origin main --tags --quiet >/dev/null 2>&1 || \
    echo "[DRY-RUN WARN] Could not fetch origin/main (continuing with local refs)."
else
  git -C "${PROJECT_ROOT}" fetch origin main --tags --quiet
fi

if git -C "${PROJECT_ROOT}" rev-parse -q --verify "refs/remotes/origin/main" >/dev/null; then
  HEAD_SHA="$(git -C "${PROJECT_ROOT}" rev-parse HEAD)"
  ORIGIN_MAIN_SHA="$(git -C "${PROJECT_ROOT}" rev-parse refs/remotes/origin/main)"
  if [[ "${HEAD_SHA}" != "${ORIGIN_MAIN_SHA}" ]]; then
    preflight_warn_or_fail "HEAD (${HEAD_SHA:0:7}) is not synchronized with origin/main (${ORIGIN_MAIN_SHA:0:7})."
  else
    echo "[OK]   HEAD matches origin/main (${HEAD_SHA:0:7})"
  fi
else
  preflight_warn_or_fail "Remote tracking ref origin/main does not exist."
fi

# 5. Absence of existing local and remote tag
if git -C "${PROJECT_ROOT}" rev-parse -q --verify "refs/tags/${TAG}" >/dev/null; then
  preflight_warn_or_fail "Local tag '${TAG}' already exists."
else
  echo "[OK]   Local tag '${TAG}' does not exist"
fi

if [[ "${DRY_RUN}" == "true" ]]; then
  REMOTE_TAG="$(git -C "${PROJECT_ROOT}" ls-remote --tags origin "refs/tags/${TAG}" 2>/dev/null || true)"
  if [[ -n "${REMOTE_TAG}" ]]; then
    preflight_warn_or_fail "Remote tag '${TAG}' already exists on origin."
  else
    echo "[OK]   Remote tag '${TAG}' not detected on origin"
  fi
else
  REMOTE_TAG="$(git -C "${PROJECT_ROOT}" ls-remote --tags origin "refs/tags/${TAG}")"
  if [[ -n "${REMOTE_TAG}" ]]; then
    echo "ERROR: Remote tag '${TAG}' already exists on origin." >&2
    exit 1
  fi
  echo "[OK]   Remote tag '${TAG}' does not exist on origin"
fi

# 6. gh CLI availability and authentication
if ! command -v gh >/dev/null 2>&1; then
  preflight_warn_or_fail "GitHub CLI ('gh') is not installed or not in PATH."
elif ! gh auth status >/dev/null 2>&1; then
  preflight_warn_or_fail "GitHub CLI ('gh') is not authenticated. Run 'gh auth login'."
else
  echo "[OK]   GitHub CLI ('gh') is available and authenticated"
fi

# 7. Optional --tap-dir validation
if [[ -n "${TAP_DIR}" ]]; then
  case "${TAP_DIR}" in
    /*) ;;
    *) TAP_DIR="${PWD}/${TAP_DIR}" ;;
  esac
  if [[ ! -d "${TAP_DIR}" ]]; then
    echo "ERROR: --tap-dir does not exist or is not a directory: ${TAP_DIR}" >&2
    exit 1
  fi
  if ! git -C "${TAP_DIR}" rev-parse --is-inside-work-tree >/dev/null 2>&1; then
    echo "ERROR: --tap-dir is not a git repository: ${TAP_DIR}" >&2
    exit 1
  fi
  if [[ -n "$(git -C "${TAP_DIR}" status --porcelain)" ]]; then
    preflight_warn_or_fail "Tap repository is not clean: ${TAP_DIR}"
  else
    echo "[OK]   Tap repository is clean (${TAP_DIR})"
  fi
  TAP_BRANCH="$(git -C "${TAP_DIR}" rev-parse --abbrev-ref HEAD)"
  if [[ "${TAP_BRANCH}" != "main" ]]; then
    preflight_warn_or_fail "Tap repository branch is '${TAP_BRANCH}', expected 'main' (${TAP_DIR})."
  else
    echo "[OK]   Tap repository branch is main (${TAP_DIR})"
  fi
  if [[ "${DRY_RUN}" == "true" ]]; then
    git -C "${TAP_DIR}" fetch origin main --quiet >/dev/null 2>&1 || \
      echo "[DRY-RUN WARN] Could not fetch origin/main in tap repository (continuing with local refs)."
  else
    git -C "${TAP_DIR}" fetch origin main --quiet
  fi
  if git -C "${TAP_DIR}" rev-parse -q --verify "refs/remotes/origin/main" >/dev/null; then
    TAP_HEAD_SHA="$(git -C "${TAP_DIR}" rev-parse HEAD)"
    TAP_ORIGIN_MAIN_SHA="$(git -C "${TAP_DIR}" rev-parse refs/remotes/origin/main)"
    if [[ "${TAP_HEAD_SHA}" != "${TAP_ORIGIN_MAIN_SHA}" ]]; then
      preflight_warn_or_fail "Tap repository HEAD (${TAP_HEAD_SHA:0:7}) is not synchronized with origin/main (${TAP_ORIGIN_MAIN_SHA:0:7}) (${TAP_DIR})."
    else
      echo "[OK]   Tap repository HEAD matches origin/main (${TAP_HEAD_SHA:0:7})"
    fi
  else
    preflight_warn_or_fail "Tap repository remote tracking ref origin/main does not exist (${TAP_DIR})."
  fi
fi

# 8. Resolve Portable Ruby for Homebrew formula validation
RUBY_BIN="$(resolve_portable_ruby)"
echo "[OK]   Formula validator Ruby: ${RUBY_BIN}"

# Quality gates (unless --skip-tests)
if [[ "${SKIP_TESTS}" == "true" ]]; then
  echo "==> Skipping quality gates (--skip-tests)."
else
  echo "==> Running Maven, Go, and Bash quality gates..."
  vp_require_openapi_jar
  export VP_OPENAPI_JAR

  (
    cd "${PROJECT_ROOT}"
    ./mvnw -B -q "-Dvp.openapi.jar=${VP_OPENAPI_JAR}" verify
  )
  (
    cd "${PROJECT_ROOT}/mcp-server"
    unformatted="$(gofmt -l .)"
    if [[ -n "${unformatted}" ]]; then
      echo "ERROR: Unformatted Go files detected:" >&2
      echo "${unformatted}" >&2
      exit 1
    fi
    go vet ./...
    go test -race -count=1 ./...
    go vet -tags=e2e ./e2e/...
  )
  (
    cd "${PROJECT_ROOT}"
    bash -n scripts/*.sh
    if command -v shellcheck >/dev/null 2>&1; then
      shellcheck -x -S error scripts/*.sh
    fi
  )
  echo "[OK]   All quality gates passed"
fi

# Temp workspace cleaned up on exit (used for dry-run packaging and/or tap clone)
TMP_WORK_DIR="$(mktemp -d "${TMPDIR:-/tmp}/vp-mcp-bridge-publish.XXXXXX")"
trap 'rm -rf "${TMP_WORK_DIR}"' EXIT

if [[ "${DRY_RUN}" == "true" ]]; then
  OUTPUT_DIR="${TMP_WORK_DIR}/dist/${TAG}"
else
  OUTPUT_DIR="${PROJECT_ROOT}/dist/${TAG}"
fi

echo "==> Packaging release artifacts via scripts/package-release.sh..."
"${PROJECT_ROOT}/scripts/package-release.sh" --version "${VERSION}" --output-dir "${OUTPUT_DIR}"

RELEASE_ASSETS=(
  "${OUTPUT_DIR}/vp-mcp-bridge-plugin-${VERSION}.tar.gz"
  "${OUTPUT_DIR}/vp-mcp-bridge_${VERSION}_darwin_amd64.tar.gz"
  "${OUTPUT_DIR}/vp-mcp-bridge_${VERSION}_darwin_arm64.tar.gz"
  "${OUTPUT_DIR}/vp-mcp-bridge_${VERSION}_linux_amd64.tar.gz"
  "${OUTPUT_DIR}/vp-mcp-bridge_${VERSION}_linux_arm64.tar.gz"
  "${OUTPUT_DIR}/checksums.txt"
)

for asset in "${RELEASE_ASSETS[@]}"; do
  if [[ ! -f "${asset}" ]]; then
    echo "ERROR: Expected release asset missing: ${asset}" >&2
    exit 1
  fi
done

FORMULA_RENDERED="${OUTPUT_DIR}/vp-mcp-bridge.rb"
if [[ ! -f "${FORMULA_RENDERED}" ]]; then
  echo "ERROR: Rendered Homebrew formula missing: ${FORMULA_RENDERED}" >&2
  exit 1
fi

echo "==> Validating rendered Homebrew formula syntax..."
"${RUBY_BIN}" --disable-gems -c "${FORMULA_RENDERED}"

if [[ "${DRY_RUN}" == "true" ]]; then
  echo ""
  echo "==> [DRY-RUN] No tags, pushes, releases, or tap modifications were performed."

  if [[ -n "${TAP_DIR}" ]]; then
    TAP_FORMULA="${TAP_DIR}/Formula/vp-mcp-bridge.rb"
    if [[ -f "${TAP_FORMULA}" ]]; then
      echo "==> [DRY-RUN] Formula diff vs ${TAP_FORMULA}:"
      diff -u "${TAP_FORMULA}" "${FORMULA_RENDERED}" || true
    else
      echo "==> [DRY-RUN] ${TAP_FORMULA} does not exist yet and would be created."
    fi
  fi

  echo ""
  echo "Planned real execution commands:"
  echo "  1. git -C \"${PROJECT_ROOT}\" tag -a \"${TAG}\" -m \"Release ${TAG}\""
  echo "  2. git -C \"${PROJECT_ROOT}\" push origin \"${TAG}\""
  echo "  3. (cd \"${PROJECT_ROOT}\" && gh release create \"${TAG}\" --title \"${TAG}\" --generate-notes \\"
  for asset in "${RELEASE_ASSETS[@]}"; do
    echo "       \"${PROJECT_ROOT}/dist/${TAG}/$(basename "${asset}")\" \\"
  done
  echo "     )"
  if [[ -n "${TAP_DIR}" ]]; then
    echo "  4. cp \"${PROJECT_ROOT}/dist/${TAG}/vp-mcp-bridge.rb\" \"${TAP_DIR}/Formula/vp-mcp-bridge.rb\""
    echo "  5. \"${RUBY_BIN}\" --disable-gems -c \"${TAP_DIR}/Formula/vp-mcp-bridge.rb\""
    echo "  6. git -C \"${TAP_DIR}\" add Formula/vp-mcp-bridge.rb && git -C \"${TAP_DIR}\" commit -m \"vp-mcp-bridge ${VERSION}\" && git -C \"${TAP_DIR}\" push"
  else
    echo "  4. gh repo clone ${TAP_REPO_SLUG} <tmp-tap-dir> (fallback: git clone ${TAP_REPO_URL} <tmp-tap-dir>)"
    echo "  5. cp \"${PROJECT_ROOT}/dist/${TAG}/vp-mcp-bridge.rb\" <tmp-tap-dir>/Formula/vp-mcp-bridge.rb"
    echo "  6. \"${RUBY_BIN}\" --disable-gems -c <tmp-tap-dir>/Formula/vp-mcp-bridge.rb"
    echo "  7. git -C <tmp-tap-dir> add Formula/vp-mcp-bridge.rb && git -C <tmp-tap-dir> commit -m \"vp-mcp-bridge ${VERSION}\" && git -C <tmp-tap-dir> push"
  fi
  exit 0
fi

# Real execution
echo "==> Creating and pushing annotated tag ${TAG}..."
git -C "${PROJECT_ROOT}" tag -a "${TAG}" -m "Release ${TAG}"
git -C "${PROJECT_ROOT}" push origin "${TAG}"

echo "==> Creating GitHub Release ${TAG}..."
(cd "${PROJECT_ROOT}" && gh release create "${TAG}" --title "${TAG}" --generate-notes "${RELEASE_ASSETS[@]}")

if [[ -z "${TAP_DIR}" ]]; then
  TAP_DIR="${TMP_WORK_DIR}/homebrew-tap"
  echo "==> Cloning ${TAP_REPO_SLUG} into temporary directory..."
  if ! gh repo clone "${TAP_REPO_SLUG}" "${TAP_DIR}"; then
    echo "WARN: gh repo clone failed; falling back to git clone ${TAP_REPO_URL}" >&2
    git clone "${TAP_REPO_URL}" "${TAP_DIR}"
  fi
fi

mkdir -p "${TAP_DIR}/Formula"
TAP_FORMULA="${TAP_DIR}/Formula/vp-mcp-bridge.rb"
cp "${FORMULA_RENDERED}" "${TAP_FORMULA}"

echo "==> Re-validating tap formula syntax..."
"${RUBY_BIN}" --disable-gems -c "${TAP_FORMULA}"

if [[ -z "$(git -C "${TAP_DIR}" status --porcelain -- Formula/vp-mcp-bridge.rb)" ]]; then
  echo "[OK]   Tap formula is already up to date; no commit needed."
else
  echo "==> Committing and pushing updated formula to tap repository..."
  git -C "${TAP_DIR}" add Formula/vp-mcp-bridge.rb
  git -C "${TAP_DIR}" commit -m "vp-mcp-bridge ${VERSION}"
  git -C "${TAP_DIR}" push
fi

echo ""
echo "[OK]   Release ${TAG} published and Homebrew tap updated."
