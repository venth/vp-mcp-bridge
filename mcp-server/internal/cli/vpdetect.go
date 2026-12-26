package cli

import (
	"encoding/xml"
	"fmt"
	"io"
	"os"
	"path/filepath"
	"regexp"
	"sort"
	"strconv"
	"strings"
)

// VPInstallInfo describes a detected Visual Paradigm installation and its compatibility.
type VPInstallInfo struct {
	Detected     bool
	Path         string
	Version      string
	VersionKnown bool
	Compatible   bool
	Explicit     bool
}

type parsedVersion struct {
	major int
	minor int
	patch int
}

type vpCandidate struct {
	info   VPInstallInfo
	parsed parsedVersion
	order  int
}

var (
	versionNumberPattern = regexp.MustCompile(`(\d+)\.(\d+)(?:\.(\d+))?`)
	i4jVersionPattern    = regexp.MustCompile(`name="sys\.version"[^>]*value="([^"]+)"|value="([^"]+)"[^>]*name="sys\.version"`)
)

// IsSupportedVPVersion checks whether version is >= 18.1.
func IsSupportedVPVersion(version string) (bool, error) {
	pv, err := parseSemver(version)
	if err != nil {
		return false, err
	}
	return compareVersions(pv, parsedVersion{major: 18, minor: 1, patch: 0}) >= 0, nil
}

func isVersionAtLeast(version string, min parsedVersion) bool {
	pv, err := parseSemver(version)
	if err != nil {
		return false
	}
	return compareVersions(pv, min) >= 0
}

func compareVersions(a, b parsedVersion) int {
	if a.major != b.major {
		if a.major > b.major {
			return 1
		}
		return -1
	}
	if a.minor != b.minor {
		if a.minor > b.minor {
			return 1
		}
		return -1
	}
	if a.patch != b.patch {
		if a.patch > b.patch {
			return 1
		}
		return -1
	}
	return 0
}

func parseSemver(version string) (parsedVersion, error) {
	matches := versionNumberPattern.FindStringSubmatch(strings.TrimSpace(version))
	if len(matches) < 3 {
		return parsedVersion{}, fmt.Errorf("cannot parse Visual Paradigm version %q", version)
	}
	major, err := strconv.Atoi(matches[1])
	if err != nil {
		return parsedVersion{}, fmt.Errorf("invalid major version in %q: %w", version, err)
	}
	minor, err := strconv.Atoi(matches[2])
	if err != nil {
		return parsedVersion{}, fmt.Errorf("invalid minor version in %q: %w", version, err)
	}
	patch := 0
	if len(matches) >= 4 && matches[3] != "" {
		patch, err = strconv.Atoi(matches[3])
		if err != nil {
			return parsedVersion{}, fmt.Errorf("invalid patch version in %q: %w", version, err)
		}
	}
	return parsedVersion{major: major, minor: minor, patch: patch}, nil
}

// DetectVP inspects explicitDir (or standard OS install locations) to locate Visual Paradigm
// and verify 18.1+ compatibility.
func DetectVP(env *Env, explicitDir string) (VPInstallInfo, error) {
	env = env.normalize()
	dir := strings.TrimSpace(explicitDir)
	explicit := dir != ""
	if !explicit {
		dir = strings.TrimSpace(env.Getenv(EnvVPHome))
		explicit = dir != ""
	}

	if explicit {
		stat, err := os.Stat(dir)
		if err != nil || !stat.IsDir() {
			return VPInstallInfo{Explicit: true, Path: dir}, fmt.Errorf("Visual Paradigm directory does not exist: %s", dir)
		}
		info, _ := inspectVPDir(dir, true)
		return info, nil
	}

	var found []vpCandidate
	for _, candidate := range detectVPCandidates(env) {
		stat, err := os.Stat(candidate)
		if err == nil && stat.IsDir() {
			info, pv := inspectVPDir(candidate, false)
			found = append(found, vpCandidate{
				info:   info,
				parsed: pv,
				order:  len(found),
			})
		}
	}
	if len(found) == 0 {
		return VPInstallInfo{Detected: false}, nil
	}

	sort.SliceStable(found, func(i, j int) bool {
		a, b := found[i], found[j]
		if a.info.Compatible != b.info.Compatible {
			return a.info.Compatible
		}
		if a.info.VersionKnown != b.info.VersionKnown {
			return a.info.VersionKnown
		}
		if a.info.VersionKnown {
			if cmp := compareVersions(a.parsed, b.parsed); cmp != 0 {
				return cmp > 0
			}
		}
		if (a.info.Version != "") != (b.info.Version != "") {
			return a.info.Version != ""
		}
		return a.order < b.order
	})

	return found[0].info, nil
}

func detectVPCandidates(env *Env) []string {
	var patterns []string
	switch env.GOOS {
	case "darwin":
		patterns = []string{
			"/Applications/Visual Paradigm.app",
			"/Applications/Visual Paradigm*.app",
		}
		if home, err := env.UserHomeDir(); err == nil && home != "" {
			patterns = append(patterns, filepath.Join(home, "Applications", "Visual Paradigm*.app"))
		}
	case "linux":
		patterns = []string{
			"/opt/Visual_Paradigm*",
			"/usr/local/Visual_Paradigm*",
		}
		if home, err := env.UserHomeDir(); err == nil && home != "" {
			patterns = append(patterns, filepath.Join(home, "Visual_Paradigm*"))
		}
	}

	seen := map[string]bool{}
	var out []string
	for _, pat := range patterns {
		matches, err := env.Glob(pat)
		if err != nil {
			continue
		}
		sort.Strings(matches)
		for _, m := range matches {
			if !seen[m] {
				seen[m] = true
				out = append(out, m)
			}
		}
	}
	return out
}

func inspectVPDir(dir string, explicit bool) (VPInstallInfo, parsedVersion) {
	info := VPInstallInfo{
		Detected: true,
		Path:     dir,
		Explicit: explicit,
	}

	var pv parsedVersion
	version := detectVPVersionFromDir(dir)
	if version != "" {
		info.Version = version
		if parsed, err := parseSemver(version); err == nil {
			pv = parsed
			info.VersionKnown = true
			info.Compatible = compareVersions(parsed, parsedVersion{major: 18, minor: 1, patch: 0}) >= 0
		}
	}
	return info, pv
}

func detectVPVersionFromDir(dir string) string {
	// 1. macOS bundle Info.plist (direct .app dir or Contents/Resources/app inside .app)
	plistCandidates := []string{
		filepath.Join(dir, "Contents", "Info.plist"),
		filepath.Join(dir, "..", "..", "Info.plist"),
	}
	for _, plistPath := range plistCandidates {
		if f, err := os.Open(plistPath); err == nil {
			ver := ParsePlistVersion(f)
			_ = f.Close()
			if ver != "" {
				return ver
			}
		}
	}

	// 2. Linux/install4j metadata files
	i4jCandidates := []string{
		filepath.Join(dir, ".install4j", "i4jparams.conf"),
		filepath.Join(dir, "Application", ".install4j", "i4jparams.conf"),
	}
	for _, p := range i4jCandidates {
		if data, err := os.ReadFile(p); err == nil {
			if m := i4jVersionPattern.FindSubmatch(data); len(m) >= 3 {
				if len(m[1]) > 0 {
					return strings.TrimSpace(string(m[1]))
				}
				if len(m[2]) > 0 {
					return strings.TrimSpace(string(m[2]))
				}
			}
		}
	}

	// 3. product.properties or version.txt
	propCandidates := []string{
		filepath.Join(dir, "resources", "product.properties"),
		filepath.Join(dir, "Application", "resources", "product.properties"),
		filepath.Join(dir, "version.txt"),
	}
	for _, p := range propCandidates {
		if data, err := os.ReadFile(p); err == nil {
			if ver := parseVersionFromText(string(data)); ver != "" {
				return ver
			}
		}
	}

	// 4. Fallback: version embedded in directory name (e.g., Visual_Paradigm_18.1)
	if m := versionNumberPattern.FindString(filepath.Base(filepath.Clean(dir))); m != "" {
		return m
	}
	return ""
}

func parseVersionFromText(text string) string {
	for _, line := range strings.Split(text, "\n") {
		trimmed := strings.TrimSpace(line)
		if trimmed == "" || strings.HasPrefix(trimmed, "#") {
			continue
		}
		if strings.Contains(trimmed, "=") {
			parts := strings.SplitN(trimmed, "=", 2)
			key := strings.ToLower(strings.TrimSpace(parts[0]))
			if key == "version" || key == "product.version" || key == "vp.version" {
				if m := versionNumberPattern.FindString(parts[1]); m != "" {
					return m
				}
			}
		} else if m := versionNumberPattern.FindString(trimmed); m != "" {
			return m
		}
	}
	return ""
}

// ParsePlistVersion extracts CFBundleShortVersionString (falling back to CFBundleVersion)
// from an Apple XML Info.plist stream.
func ParsePlistVersion(r io.Reader) string {
	dec := xml.NewDecoder(io.LimitReader(r, 1<<20))
	var currentKey string
	var shortVersion string
	var bundleVersion string

	for {
		tok, err := dec.Token()
		if err != nil {
			break
		}
		se, ok := tok.(xml.StartElement)
		if !ok {
			continue
		}
		switch se.Name.Local {
		case "key":
			var key string
			if err := dec.DecodeElement(&key, &se); err == nil {
				currentKey = strings.TrimSpace(key)
			}
		case "string":
			var val string
			if err := dec.DecodeElement(&val, &se); err == nil {
				val = strings.TrimSpace(val)
				switch currentKey {
				case "CFBundleShortVersionString":
					shortVersion = val
				case "CFBundleVersion":
					bundleVersion = val
				}
			}
			currentKey = ""
		default:
			if se.Name.Local != "plist" && se.Name.Local != "dict" {
				currentKey = ""
			}
		}
	}

	if shortVersion != "" {
		return shortVersion
	}
	return bundleVersion
}
