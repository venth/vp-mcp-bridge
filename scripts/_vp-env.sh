#!/usr/bin/env bash
# Shared environment loader and Visual Paradigm path resolver for scripts/*.sh.
#
# Value resolution priority (highest to lowest):
#   1. Environment variables already set in the current shell.
#   2. Key-value pairs in <repo-root>/.env.local (parsed safely without eval/source).
#   3. Lightweight OS-based auto-detection for standard Visual Paradigm locations.
#   4. Explicit error messages via vp_require_* helpers.

if [[ -n "${_VP_ENV_LOADED:-}" ]]; then
  return 0 2>/dev/null || exit 0
fi
_VP_ENV_LOADED=1

_VP_ENV_SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
VP_REPO_ROOT="${VP_REPO_ROOT:-$(cd "${_VP_ENV_SCRIPT_DIR}/.." && pwd)}"

_vp_trim_ws() {
  local s="$1"
  s="${s#"${s%%[![:space:]]*}"}"
  s="${s%"${s##*[![:space:]]}"}"
  printf '%s' "$s"
}

_vp_load_env_file() {
  local env_file="$1"
  [[ -f "$env_file" ]] || return 0

  local raw_line line key val first_char last_char
  while IFS= read -r raw_line || [[ -n "$raw_line" ]]; do
    # Strip trailing CR for CRLF compatibility
    raw_line="${raw_line%$'\r'}"
    line="$(_vp_trim_ws "$raw_line")"

    # Skip blank lines and comments
    if [[ -z "$line" || "${line:0:1}" == "#" ]]; then
      continue
    fi

    # Require KEY=VALUE format
    if [[ "$line" != *=* ]]; then
      continue
    fi

    key="$(_vp_trim_ws "${line%%=*}")"
    val="$(_vp_trim_ws "${line#*=}")"

    # Validate shell identifier strictly (never eval/source arbitrary code)
    if [[ ! "$key" =~ ^[A-Za-z_][A-Za-z0-9_]*$ ]]; then
      continue
    fi

    # Strip matching surrounding single or double quotes
    if [[ "${#val}" -ge 2 ]]; then
      first_char="${val:0:1}"
      last_char="${val:${#val}-1:1}"
      if [[ ( "$first_char" == '"' && "$last_char" == '"' ) || ( "$first_char" == "'" && "$last_char" == "'" ) ]]; then
        val="${val:1:${#val}-2}"
      fi
    fi

    # Priority 1: never overwrite variables already set in the shell
    if [[ -z "${!key+x}" ]]; then
      printf -v "$key" '%s' "$val"
    fi
  done < "$env_file"
}

_vp_detect_home() {
  local os_name="$1"
  local candidate
  case "$os_name" in
    Darwin)
      if [[ -d "/Applications/Visual Paradigm.app" ]]; then
        printf '%s' "/Applications/Visual Paradigm.app"
        return 0
      fi
      for candidate in /Applications/Visual\ Paradigm*.app; do
        if [[ -d "$candidate" ]]; then
          printf '%s' "$candidate"
          return 0
        fi
      done
      ;;
    Linux)
      for candidate in \
        /opt/Visual_Paradigm* \
        /usr/local/Visual_Paradigm* \
        "${HOME}"/Visual_Paradigm*; do
        if [[ -d "$candidate" ]]; then
          printf '%s' "$candidate"
          return 0
        fi
      done
      ;;
  esac
  return 0
}

_vp_detect_openapi_jar() {
  local vp_home="$1"
  local os_name="$2"
  [[ -n "$vp_home" && -d "$vp_home" ]] || return 0

  local candidates=()
  if [[ "$os_name" == "Darwin" ]]; then
    candidates=(
      "${vp_home}/Contents/Resources/app/bundled/openapi.jar"
      "${vp_home}/Contents/Resources/app/lib/openapi.jar"
    )
  else
    candidates=(
      "${vp_home}/bundled/openapi.jar"
      "${vp_home}/lib/openapi.jar"
      "${vp_home}/Application/bundled/openapi.jar"
      "${vp_home}/Application/lib/openapi.jar"
    )
  fi

  local c
  for c in "${candidates[@]}"; do
    if [[ -f "$c" ]]; then
      printf '%s' "$c"
      return 0
    fi
  done
  return 0
}

_vp_detect_java_bin() {
  local vp_home="$1"
  local os_name="$2"
  [[ -n "$vp_home" && -d "$vp_home" ]] || return 0

  local candidates=()
  if [[ "$os_name" == "Darwin" ]]; then
    candidates=(
      "${vp_home}/Contents/Resources/jre.bundle/Contents/Home/bin/java"
      "${vp_home}/Contents/Resources/jre.bundle/Contents/Home/jre/bin/java"
      "${vp_home}/Contents/Resources/jre/bin/java"
      "${vp_home}/Contents/Resources/app/jre/bin/java"
    )
  else
    candidates=(
      "${vp_home}/jre/bin/java"
      "${vp_home}/Application/jre/bin/java"
    )
  fi

  local c
  for c in "${candidates[@]}"; do
    if [[ -x "$c" ]]; then
      printf '%s' "$c"
      return 0
    fi
  done
  return 0
}

_vp_detect_bin_dir() {
  local vp_home="$1"
  local os_name="$2"
  [[ -n "$vp_home" && -d "$vp_home" ]] || return 0

  local candidates=()
  if [[ "$os_name" == "Darwin" ]]; then
    candidates=(
      "${vp_home}/Contents/Resources/app/bin"
    )
  else
    candidates=(
      "${vp_home}/bin"
      "${vp_home}/Application/bin"
    )
  fi

  local c
  for c in "${candidates[@]}"; do
    if [[ -d "$c" ]]; then
      printf '%s' "$c"
      return 0
    fi
  done
  return 0
}

_vp_detect_plugins_dir() {
  local os_name="$1"
  case "$os_name" in
    Darwin)
      printf '%s' "${HOME}/Library/Application Support/VisualParadigm/plugins"
      ;;
    Linux)
      printf '%s' "${XDG_CONFIG_HOME:-${HOME}/.config}/VisualParadigm/plugins"
      ;;
    MINGW*|MSYS*|CYGWIN*)
      if [[ -n "${APPDATA:-}" ]]; then
        printf '%s' "${APPDATA}/VisualParadigm/plugins"
      fi
      ;;
  esac
  return 0
}

vp_resolve_derived_paths() {
  local os_name
  os_name="$(uname -s)"

  if [[ -z "${VP_OPENAPI_JAR:-}" && -n "${VP_HOME:-}" ]]; then
    VP_OPENAPI_JAR="$(_vp_detect_openapi_jar "${VP_HOME}" "${os_name}")"
  fi

  if [[ -z "${VP_JAVA_BIN:-}" ]]; then
    if [[ -n "${VP_E2E_JAVA_BIN:-}" ]]; then
      VP_JAVA_BIN="${VP_E2E_JAVA_BIN}"
    elif [[ -n "${VP_HOME:-}" ]]; then
      VP_JAVA_BIN="$(_vp_detect_java_bin "${VP_HOME}" "${os_name}")"
    fi
  fi

  if [[ -z "${VP_BIN_DIR:-}" && -n "${VP_HOME:-}" ]]; then
    VP_BIN_DIR="$(_vp_detect_bin_dir "${VP_HOME}" "${os_name}")"
  fi
}

_vp_init_env() {
  local os_name
  os_name="$(uname -s)"

  # Step 2: load .env.local without overwriting variables already set in shell
  _vp_load_env_file "${VP_REPO_ROOT}/.env.local"

  # Backward-compatible fallbacks for VP_HOME
  if [[ -z "${VP_HOME:-}" ]]; then
    if [[ -n "${VP_APP_DIR:-}" ]]; then
      VP_HOME="${VP_APP_DIR}"
    elif [[ -n "${VP_E2E_VP_APP:-}" ]]; then
      VP_HOME="${VP_E2E_VP_APP}"
    fi
  fi

  # Step 3: OS-based auto-detection for unset values
  if [[ -z "${VP_HOME:-}" ]]; then
    VP_HOME="$(_vp_detect_home "${os_name}")"
  fi

  vp_resolve_derived_paths

  if [[ -z "${VP_PLUGINS_DIR:-}" ]]; then
    VP_PLUGINS_DIR="$(_vp_detect_plugins_dir "${os_name}")"
  fi

  VP_API_INDEX_DIR="${VP_API_INDEX_DIR:-${VP_REPO_ROOT}/.vp-api-index}"
  VP_E2E_BASE_URL="${VP_E2E_BASE_URL:-http://127.0.0.1:19876}"
  VP_E2E_PROJECT="${VP_E2E_PROJECT:-}"
  VP_JAVADOC_DIR="${VP_JAVADOC_DIR:-}"
}

vp_require_home() {
  if [[ -z "${VP_HOME:-}" ]]; then
    echo "ERROR: Visual Paradigm installation not found. Set VP_HOME in .env.local or your shell environment." >&2
    return 1
  fi
  if [[ ! -d "${VP_HOME}" ]]; then
    echo "ERROR: VP_HOME does not exist or is not a directory: ${VP_HOME}" >&2
    return 1
  fi
}

vp_require_openapi_jar() {
  if [[ -z "${VP_OPENAPI_JAR:-}" ]]; then
    echo "ERROR: Could not locate openapi.jar. Set VP_OPENAPI_JAR (or VP_HOME) in .env.local or your shell environment." >&2
    return 1
  fi
  if [[ ! -f "${VP_OPENAPI_JAR}" ]]; then
    echo "ERROR: VP_OPENAPI_JAR does not exist: ${VP_OPENAPI_JAR}" >&2
    return 1
  fi
}

vp_require_java_bin() {
  if [[ -z "${VP_JAVA_BIN:-}" ]]; then
    echo "ERROR: Could not locate the Visual Paradigm bundled Java binary. Set VP_JAVA_BIN (or VP_HOME) in .env.local or your shell environment." >&2
    return 1
  fi
  if [[ ! -x "${VP_JAVA_BIN}" ]]; then
    echo "ERROR: VP_JAVA_BIN is not executable: ${VP_JAVA_BIN}" >&2
    return 1
  fi
}

vp_require_bin_dir() {
  if [[ -z "${VP_BIN_DIR:-}" ]]; then
    echo "ERROR: Could not locate the Visual Paradigm bin directory. Set VP_BIN_DIR (or VP_HOME) in .env.local or your shell environment." >&2
    return 1
  fi
  if [[ ! -d "${VP_BIN_DIR}" ]]; then
    echo "ERROR: VP_BIN_DIR does not exist or is not a directory: ${VP_BIN_DIR}" >&2
    return 1
  fi
}

vp_require_plugins_dir() {
  if [[ -z "${VP_PLUGINS_DIR:-}" ]]; then
    echo "ERROR: Could not determine the Visual Paradigm plugins directory. Set VP_PLUGINS_DIR in .env.local or your shell environment." >&2
    return 1
  fi
}

_vp_init_env
