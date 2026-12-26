#!/usr/bin/env bash
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
# shellcheck source=scripts/_vp-env.sh
source "${SCRIPT_DIR}/_vp-env.sh"

PROJECT_ROOT="${VP_REPO_ROOT}"
TEMPLATE_FILE="${PROJECT_ROOT}/packaging/homebrew/vp-mcp-bridge.rb.tmpl"
VERSION=""
OUTPUT_DIR=""

usage() {
  cat <<'EOF'
Usage:
  ./scripts/package-release.sh [--version <ver>] [--output-dir <dir>]

Builds the shaded Visual Paradigm plugin JAR and cross-compiled Go CLI binaries,
packages release archives, generates checksums.txt, and renders a Homebrew formula.

Options:
  --version <ver>     Release version (defaults to <version> in pom.xml)
  --output-dir <dir>  Output directory (defaults to dist/v<ver>)
  -h, --help          Show this help message
EOF
}

while [[ $# -gt 0 ]]; do
  case "$1" in
    --version)
      if [[ $# -lt 2 ]]; then
        echo "ERROR: --version requires an argument." >&2
        exit 1
      fi
      VERSION="$2"
      shift 2
      ;;
    --output-dir)
      if [[ $# -lt 2 ]]; then
        echo "ERROR: --output-dir requires an argument." >&2
        exit 1
      fi
      OUTPUT_DIR="$2"
      shift 2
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

sha256_file() {
  local file="$1"
  if command -v sha256sum >/dev/null 2>&1; then
    sha256sum "${file}" | awk '{print $1}'
  elif command -v shasum >/dev/null 2>&1; then
    shasum -a 256 "${file}" | awk '{print $1}'
  else
    echo "ERROR: Neither sha256sum nor shasum is available." >&2
    exit 1
  fi
}

PLUGIN_XML="${PROJECT_ROOT}/plugin.xml"
if [[ ! -f "${PLUGIN_XML}" ]]; then
  echo "ERROR: Expected plugin.xml not found: ${PLUGIN_XML}" >&2
  exit 1
fi

POM_VERSION="$(read_pom_version)"
if [[ -z "${POM_VERSION}" ]]; then
  echo "ERROR: Could not determine project <version> from pom.xml." >&2
  exit 1
fi

PLUGIN_XML_VERSION="$(read_plugin_xml_version)"
if [[ -z "${PLUGIN_XML_VERSION}" ]]; then
  echo "ERROR: Could not determine root version attribute from plugin.xml." >&2
  exit 1
fi

if [[ -z "${VERSION}" ]]; then
  VERSION="${POM_VERSION}"
fi
if [[ ! "${VERSION}" =~ ^[0-9]+\.[0-9]+\.[0-9]+([-.][A-Za-z0-9.]+)?$ ]]; then
  echo "ERROR: Invalid release version format: ${VERSION}" >&2
  exit 1
fi
if [[ "${VERSION}" != "${POM_VERSION}" ]]; then
  echo "ERROR: Version skew detected: release version '${VERSION}' differs from pom.xml <version>${POM_VERSION}</version>." >&2
  exit 1
fi
if [[ "${VERSION}" != "${PLUGIN_XML_VERSION}" ]]; then
  echo "ERROR: Version skew detected: release version '${VERSION}' differs from plugin.xml version=\"${PLUGIN_XML_VERSION}\"." >&2
  exit 1
fi

if [[ -z "${OUTPUT_DIR}" ]]; then
  OUTPUT_DIR="${PROJECT_ROOT}/dist/v${VERSION}"
else
  case "${OUTPUT_DIR}" in
    /*) ;;
    *) OUTPUT_DIR="${PWD}/${OUTPUT_DIR}" ;;
  esac
fi

if [[ ! -f "${TEMPLATE_FILE}" ]]; then
  echo "ERROR: Missing Homebrew formula template: ${TEMPLATE_FILE}" >&2
  exit 1
fi

vp_require_openapi_jar
export VP_OPENAPI_JAR

mkdir -p "${OUTPUT_DIR}"
STAGE_ROOT="$(mktemp -d "${TMPDIR:-/tmp}/vp-mcp-bridge-release.XXXXXX")"
trap 'rm -rf "${STAGE_ROOT}"' EXIT

echo "==> Building shaded Visual Paradigm plugin JAR..."
(
  cd "${PROJECT_ROOT}"
  ./mvnw -B -q "-Dvp.openapi.jar=${VP_OPENAPI_JAR}" clean package -DskipTests
)

PLUGIN_JAR="${PROJECT_ROOT}/target/vp-mcp-bridge.jar"

if [[ ! -f "${PLUGIN_JAR}" ]]; then
  echo "ERROR: Expected shaded plugin JAR not found: ${PLUGIN_JAR}" >&2
  exit 1
fi

# Verify shaded JAR contains relocated Gson and NEVER bundles proprietary openapi.jar classes.
JAR_ENTRIES_FILE="${STAGE_ROOT}/jar-entries.txt"
jar tf "${PLUGIN_JAR}" > "${JAR_ENTRIES_FILE}"
if grep -q '^com/vp/' "${JAR_ENTRIES_FILE}"; then
  echo "ERROR: Refusing to package ${PLUGIN_JAR}: proprietary com/vp/ classes detected!" >&2
  exit 1
fi
if ! grep -q '^io/github/venth/vpmcp/shaded/gson/' "${JAR_ENTRIES_FILE}"; then
  echo "ERROR: ${PLUGIN_JAR} does not appear to be the shaded JAR (missing relocated Gson)." >&2
  exit 1
fi

JAR_SHA256="$(sha256_file "${PLUGIN_JAR}")"

echo "==> Packaging plugin archive (vp-mcp-bridge-plugin-${VERSION}.tar.gz)..."
PLUGIN_STAGE="${STAGE_ROOT}/plugin"
mkdir -p "${PLUGIN_STAGE}"
cp "${PLUGIN_XML}" "${PLUGIN_STAGE}/plugin.xml"
cp "${PLUGIN_JAR}" "${PLUGIN_STAGE}/vp-mcp-bridge.jar"
cat > "${PLUGIN_STAGE}/compatibility.json" <<EOF
{
  "plugin_version": "${VERSION}",
  "min_vp_version": "18.1",
  "jar_sha256": "${JAR_SHA256}"
}
EOF

PLUGIN_ARCHIVE="${OUTPUT_DIR}/vp-mcp-bridge-plugin-${VERSION}.tar.gz"
COPYFILE_DISABLE=1 tar -czf "${PLUGIN_ARCHIVE}" -C "${PLUGIN_STAGE}" plugin.xml vp-mcp-bridge.jar compatibility.json
SHA256_PLUGIN="$(sha256_file "${PLUGIN_ARCHIVE}")"

build_cli_archive() {
  local goos="$1"
  local goarch="$2"
  local bin_stage="${STAGE_ROOT}/cli-${goos}-${goarch}"
  local archive_name="vp-mcp-bridge_${VERSION}_${goos}_${goarch}.tar.gz"
  local archive_path="${OUTPUT_DIR}/${archive_name}"

  mkdir -p "${bin_stage}"
  echo "==> Cross-compiling Go CLI for ${goos}/${goarch}..."
  (
    cd "${PROJECT_ROOT}/mcp-server"
    CGO_ENABLED=0 GOOS="${goos}" GOARCH="${goarch}" \
      go build -trimpath -ldflags "-s -w -X main.version=${VERSION}" \
      -o "${bin_stage}/vp-mcp-bridge" ./cmd/vp-mcp-bridge
  )
  chmod 0755 "${bin_stage}/vp-mcp-bridge"
  COPYFILE_DISABLE=1 tar -czf "${archive_path}" -C "${bin_stage}" vp-mcp-bridge
}

build_cli_archive darwin arm64
build_cli_archive darwin amd64
build_cli_archive linux amd64
build_cli_archive linux arm64

SHA256_DARWIN_ARM64="$(sha256_file "${OUTPUT_DIR}/vp-mcp-bridge_${VERSION}_darwin_arm64.tar.gz")"
SHA256_DARWIN_AMD64="$(sha256_file "${OUTPUT_DIR}/vp-mcp-bridge_${VERSION}_darwin_amd64.tar.gz")"
SHA256_LINUX_AMD64="$(sha256_file "${OUTPUT_DIR}/vp-mcp-bridge_${VERSION}_linux_amd64.tar.gz")"
SHA256_LINUX_ARM64="$(sha256_file "${OUTPUT_DIR}/vp-mcp-bridge_${VERSION}_linux_arm64.tar.gz")"

echo "==> Writing checksums.txt..."
CHECKSUMS_FILE="${OUTPUT_DIR}/checksums.txt"
: > "${CHECKSUMS_FILE}"
for archive_name in \
  "vp-mcp-bridge-plugin-${VERSION}.tar.gz" \
  "vp-mcp-bridge_${VERSION}_darwin_amd64.tar.gz" \
  "vp-mcp-bridge_${VERSION}_darwin_arm64.tar.gz" \
  "vp-mcp-bridge_${VERSION}_linux_amd64.tar.gz" \
  "vp-mcp-bridge_${VERSION}_linux_arm64.tar.gz"; do
  printf '%s  %s\n' "$(sha256_file "${OUTPUT_DIR}/${archive_name}")" "${archive_name}" >> "${CHECKSUMS_FILE}"
done

echo "==> Rendering Homebrew formula (vp-mcp-bridge.rb)..."
FORMULA_OUT="${OUTPUT_DIR}/vp-mcp-bridge.rb"
sed \
  -e "s|__VERSION__|${VERSION}|g" \
  -e "s|__SHA256_DARWIN_ARM64__|${SHA256_DARWIN_ARM64}|g" \
  -e "s|__SHA256_DARWIN_AMD64__|${SHA256_DARWIN_AMD64}|g" \
  -e "s|__SHA256_LINUX_ARM64__|${SHA256_LINUX_ARM64}|g" \
  -e "s|__SHA256_LINUX_AMD64__|${SHA256_LINUX_AMD64}|g" \
  -e "s|__SHA256_PLUGIN__|${SHA256_PLUGIN}|g" \
  "${TEMPLATE_FILE}" > "${FORMULA_OUT}"

if grep -q '__[A-Z0-9_]*__' "${FORMULA_OUT}"; then
  echo "ERROR: Unresolved template placeholder found in ${FORMULA_OUT}" >&2
  exit 1
fi

echo "Release artifacts written to: ${OUTPUT_DIR}"
ls -lh "${OUTPUT_DIR}"
