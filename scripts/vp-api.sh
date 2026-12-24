#!/usr/bin/env bash
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
# shellcheck source=scripts/_vp-env.sh
source "${SCRIPT_DIR}/_vp-env.sh"

MAX_LINES="${VP_API_MAX_LINES:-120}"

usage() {
  cat <<'EOF'
Usage:
  ./scripts/vp-api.sh find <pattern>                  Search class/interface names in openapi.jar
  ./scripts/vp-api.sh show <Class> [method_filter]    Print javap signatures + local JavaDoc (if configured)
  ./scripts/vp-api.sh search-doc <query>              Search local JavaDoc HTML files (requires VP_JAVADOC_DIR)

Environment variables (shell or .env.local):
  VP_HOME                   Visual Paradigm installation directory
  VP_OPENAPI_JAR            Path to openapi.jar (auto-derived from VP_HOME if unset)
  VP_JAVADOC_DIR            Optional path to unpacked Visual Paradigm Open API JavaDoc
  VP_API_MAX_LINES          Maximum output lines per section (default: 120)
EOF
}

resolve_javadoc_root() {
  local base="${VP_JAVADOC_DIR:-}"
  [[ -n "$base" && -d "$base" ]] || return 0
  if [[ -d "$base/com/vp" ]]; then
    printf '%s\n' "$base"
    return 0
  fi
  local found
  found="$(find "$base" -maxdepth 3 -type d -path "*/com/vp" 2>/dev/null | head -n 1 || true)"
  [[ -n "$found" ]] && printf '%s\n' "${found%/com/vp}"
}

cmd_find() {
  local pattern="${1:-}"
  [[ -n "$pattern" ]] || { echo "ERROR: Provide a class name pattern." >&2; exit 1; }
  vp_require_openapi_jar
  local vp_jar="${VP_OPENAPI_JAR}"

  python3 - "$vp_jar" "$pattern" <<'PY'
import re, sys, zipfile

jar_path, pattern = sys.argv[1], sys.argv[2]
include_inner = "$" in pattern
rx = re.compile(pattern, re.IGNORECASE)

with zipfile.ZipFile(jar_path) as zf:
    matches = sorted(
        name[:-6].replace("/", ".")
        for name in zf.namelist()
        if name.endswith(".class")
        and (include_inner or "$" not in name)
        and rx.search(name[:-6].replace("/", "."))
    )

if not matches:
    print(f"No classes matching pattern: {pattern}")
    sys.exit(1)

limit = 40
for m in matches[:limit]:
    print(m)
if len(matches) > limit:
    print(f"[... showing {limit} of {len(matches)} matches; narrow the pattern ...]")
PY
}

cmd_show() {
  local target="${1:-}"
  local method_filter="${2:-}"
  [[ -n "$target" ]] || { echo "ERROR: Provide a class name." >&2; exit 1; }

  vp_require_openapi_jar
  local vp_jar="${VP_OPENAPI_JAR}"
  local javadoc_root fqcn
  javadoc_root="$(resolve_javadoc_root)"

  fqcn="$(python3 - "$vp_jar" "$target" <<'PY'
import sys, zipfile

jar_path, target = sys.argv[1], sys.argv[2].strip()
with zipfile.ZipFile(jar_path) as zf:
    classes = [n[:-6].replace("/", ".") for n in zf.namelist() if n.endswith(".class")]

if "." in target:
    exact = [c for c in classes if c == target]
    if exact:
        print(exact[0])
        sys.exit(0)
    ci = [c for c in classes if c.lower() == target.lower()]
    if len(ci) == 1:
        print(ci[0])
        sys.exit(0)
    print(f"NOT_FOUND:{target}", file=sys.stderr)
    sys.exit(1)

include_inner = "$" in target
exact_simple = [
    c for c in classes
    if (include_inner or "$" not in c) and c.rsplit(".", 1)[-1] == target
]
if not exact_simple:
    exact_simple = [
        c for c in classes
        if (include_inner or "$" not in c) and c.rsplit(".", 1)[-1].lower() == target.lower()
    ]

if len(exact_simple) == 1:
    print(exact_simple[0])
    sys.exit(0)

if len(exact_simple) > 1:
    print("AMBIGUOUS", file=sys.stderr)
    for c in sorted(exact_simple):
        print(f"  {c}", file=sys.stderr)
    sys.exit(2)

suggestions = sorted([c for c in classes if ("$" not in c) and target.lower() in c.lower()])[:15]
print(f"NOT_FOUND:{target}", file=sys.stderr)
for s in suggestions:
    print(f"  {s}", file=sys.stderr)
sys.exit(1)
PY
  )" || {
    local rc=$?
    if [[ $rc -eq 2 ]]; then
      echo "Specify a fully qualified class name from the list above." >&2
    else
      echo "Exact class '$target' not found in openapi.jar." >&2
    fi
    exit "$rc"
  }

  echo "=== JAVAP: $fqcn ==="
  python3 - "$vp_jar" "$fqcn" "$method_filter" "$MAX_LINES" <<'PY'
import re, subprocess, sys

jar_path, fqcn, flt, max_lines = sys.argv[1], sys.argv[2], sys.argv[3], int(sys.argv[4])
proc = subprocess.run(["javap", "-cp", jar_path, fqcn], capture_output=True, text=True)
if proc.returncode != 0:
    print(proc.stderr.strip(), file=sys.stderr)
    sys.exit(proc.returncode)

lines = proc.stdout.splitlines()
if not flt:
    print("\n".join(lines[:max_lines]))
    if len(lines) > max_lines:
        print(f"[... truncated {len(lines) - max_lines} lines; add a method filter ...]")
else:
    rx = re.compile(flt, re.IGNORECASE)
    header, body, in_body = [], [], False
    for line in lines:
        if not in_body:
            header.append(line)
            if "{" in line:
                in_body = True
        elif line.strip() == "}":
            continue
        elif rx.search(line):
            body.append(line)
    print("\n".join(header))
    if body:
        for b in body[:max_lines]:
            print(b)
        if len(body) > max_lines:
            print(f"  // [... truncated {len(body) - max_lines} matching signatures ...]")
    else:
        print(f"  // No signatures matching filter: {flt}")
    print("}")
PY

  if [[ -n "$javadoc_root" ]]; then
    local html_path="$javadoc_root/${fqcn//.//}.html"
    if [[ -f "$html_path" ]]; then
      echo ""
      echo "=== JAVADOC: $fqcn ==="
      python3 - "$html_path" "$method_filter" "$MAX_LINES" <<'PY'
from html.parser import HTMLParser
import re, sys

html_path, flt, max_lines = sys.argv[1], sys.argv[2], int(sys.argv[3])
SKIP_TAGS = {"script", "style", "nav", "header", "footer", "noscript"}
SKIP_DIV_CLASSES = {"topnav", "bottomnav", "subnav", "fixednav", "skipnav", "legalcopy", "sub-nav"}
BLOCK_TAGS = {"p", "div", "li", "tr", "h1", "h2", "h3", "h4", "h5", "h6", "dt", "dd", "br", "pre", "section", "hr"}

class CleanDocParser(HTMLParser):
    def __init__(self):
        super().__init__()
        self.skip_tag_depth = 0
        self.skip_div_depth = 0
        self.parts = []

    def handle_starttag(self, tag, attrs):
        t = tag.lower()
        if t in SKIP_TAGS:
            self.skip_tag_depth += 1
            return
        if t == "div":
            cls = (dict(attrs).get("class") or "").lower().split()
            if self.skip_div_depth > 0 or any(c in SKIP_DIV_CLASSES for c in cls):
                self.skip_div_depth += 1
                return
        if self.skip_tag_depth == 0 and self.skip_div_depth == 0 and t in BLOCK_TAGS:
            self.parts.append("\n")

    def handle_endtag(self, tag):
        t = tag.lower()
        if t in SKIP_TAGS and self.skip_tag_depth > 0:
            self.skip_tag_depth -= 1
            return
        if t == "div" and self.skip_div_depth > 0:
            self.skip_div_depth -= 1
            return
        if self.skip_tag_depth == 0 and self.skip_div_depth == 0 and t in BLOCK_TAGS:
            self.parts.append("\n")

    def handle_data(self, data):
        if self.skip_tag_depth == 0 and self.skip_div_depth == 0:
            self.parts.append(data)

with open(html_path, "r", encoding="utf-8", errors="replace") as f:
    parser = CleanDocParser()
    parser.feed(f.read())

noise = {
    "skip navigation links", "overview", "package", "class", "use", "tree",
    "deprecated", "index", "help", "prev class", "next class", "frames",
    "no frames", "all classes", "summary:", "detail:", "nested |", "field |",
    "constr |", "method"
}
clean, prev_blank = [], True
for l in "".join(parser.parts).splitlines():
    s = re.sub(r"\s+", " ", l).strip()
    if not s:
        if not prev_blank:
            clean.append("")
            prev_blank = True
        continue
    if s.lower() in noise:
        continue
    clean.append(s)
    prev_blank = False

if flt:
    rx = re.compile(flt, re.IGNORECASE)
    selected, i = [], 0
    while i < len(clean) and len(selected) < max_lines:
        if rx.search(clean[i]):
            start, end = max(0, i - 1), min(len(clean), i + 8)
            selected.extend(clean[start:end])
            selected.append("---")
            i = end
        else:
            i += 1
    print("\n".join(selected[:max_lines]) if selected else f"No JavaDoc snippets matching filter: {flt}")
else:
    print("\n".join(clean[:max_lines]))
    if len(clean) > max_lines:
        print(f"[... truncated {len(clean) - max_lines} JavaDoc lines; add a method filter ...]")
PY
    fi
  fi
}

cmd_search_doc() {
  local query="${1:-}"
  [[ -n "$query" ]] || { echo "ERROR: Provide a search query." >&2; exit 1; }
  local javadoc_root
  javadoc_root="$(resolve_javadoc_root)"
  if [[ -z "$javadoc_root" ]]; then
    echo "ERROR: Local JavaDoc directory is not configured or does not exist. Set VP_JAVADOC_DIR in .env.local or your shell environment." >&2
    exit 1
  fi

  python3 - "$javadoc_root" "$query" <<'PY'
import html, os, re, sys

root, query = sys.argv[1], sys.argv[2]
rx = re.compile(re.escape(query), re.IGNORECASE)
tag_rx = re.compile(r"<[^>]+>")
skip_prefixes = ("package-", "overview", "index", "allclasses", "deprecated", "help", "constant-values", "serialized-form")
hits = 0

for dirpath, _, filenames in os.walk(os.path.join(root, "com", "vp")):
    for fn in sorted(filenames):
        if not fn.endswith(".html") or fn.startswith(skip_prefixes):
            continue
        full = os.path.join(dirpath, fn)
        with open(full, "r", encoding="utf-8", errors="replace") as f:
            raw = f.read()
        if not rx.search(raw):
            continue
        lines = [re.sub(r"\s+", " ", ln).strip() for ln in html.unescape(tag_rx.sub(" ", raw)).splitlines()]
        matched = [ln for ln in lines if ln and rx.search(ln)][:2]
        if not matched:
            continue
        print(f"- {os.path.relpath(full, root)[:-5].replace(os.sep, '.')}")
        for m in matched:
            print(f"    {m[:180]}")
        hits += 1
        if hits >= 20:
            print("[... reached limit of 20 classes; narrow the query ...]")
            sys.exit(0)

if hits == 0:
    print(f"No JavaDoc matches found for query: {query}")
    sys.exit(1)
PY
}

case "${1:-help}" in
  find)       cmd_find "${2:-}" ;;
  show)       cmd_show "${2:-}" "${3:-}" ;;
  search-doc) cmd_search_doc "${2:-}" ;;
  help|-h|--help) usage ;;
  *) echo "ERROR: Unknown command: ${1:-}" >&2; usage >&2; exit 1 ;;
esac
