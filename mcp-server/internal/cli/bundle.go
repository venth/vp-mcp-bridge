package cli

import (
	"archive/tar"
	"compress/gzip"
	"crypto/sha256"
	"encoding/hex"
	"encoding/json"
	"errors"
	"fmt"
	"io"
	"os"
	"path"
	"path/filepath"
	"sort"
	"strings"
)

// PluginBundle describes a resolved source of plugin.xml and vp-mcp-bridge.jar.
type PluginBundle struct {
	Path      string
	IsArchive bool
}

// ResolveBundle searches for plugin assets in priority order:
//  1. --plugin-archive flag
//  2. VP_MCP_PLUGIN_ARCHIVE env var
//  3. <exe-dir>/../share/vp-mcp-bridge/
//  4. <exe-dir>/../libexec/
//  5. <exe-dir>/
func ResolveBundle(env *Env, archiveFlag string) (PluginBundle, error) {
	env = env.normalize()

	if explicit := strings.TrimSpace(archiveFlag); explicit != "" {
		return resolveBundleCandidate(explicit, true)
	}
	if envPath := strings.TrimSpace(env.Getenv(EnvPluginArchive)); envPath != "" {
		return resolveBundleCandidate(envPath, true)
	}

	var searched []string
	if exePath, err := env.Executable(); err == nil && strings.TrimSpace(exePath) != "" {
		if resolved, err := filepath.EvalSymlinks(exePath); err == nil {
			exePath = resolved
		}
		exeDir := filepath.Dir(exePath)
		candidates := []string{
			filepath.Clean(filepath.Join(exeDir, "..", "share", PluginDirName)),
			filepath.Clean(filepath.Join(exeDir, "..", "libexec")),
			exeDir,
		}
		for _, dir := range candidates {
			searched = append(searched, dir)
			if bundle, err := resolveBundleCandidate(dir, false); err == nil {
				return bundle, nil
			}
		}
	}

	return PluginBundle{}, fmt.Errorf(
		"could not locate bundled plugin assets (%s + %s or plugin .tar.gz); searched %v — pass --plugin-archive or set %s",
		PluginXMLFile, PluginJARFile, searched, EnvPluginArchive,
	)
}

func resolveBundleCandidate(candidate string, explicit bool) (PluginBundle, error) {
	info, err := os.Stat(candidate)
	if err != nil {
		if explicit {
			return PluginBundle{}, fmt.Errorf("plugin archive/directory not found at %s: %w", candidate, err)
		}
		return PluginBundle{}, err
	}

	if !info.IsDir() {
		if !isTarGzPath(candidate) {
			return PluginBundle{}, fmt.Errorf("unsupported plugin archive format %q (expected .tar.gz/.tgz or unpacked directory)", candidate)
		}
		return PluginBundle{Path: candidate, IsArchive: true}, nil
	}

	// Unpacked directory containing plugin.xml + vp-mcp-bridge.jar
	xmlPath := filepath.Join(candidate, PluginXMLFile)
	jarPath := filepath.Join(candidate, PluginJARFile)
	if isRegularFile(xmlPath) && isRegularFile(jarPath) {
		return PluginBundle{Path: candidate, IsArchive: false}, nil
	}

	// Directory containing a plugin .tar.gz archive
	matches, err := filepath.Glob(filepath.Join(candidate, "vp-mcp-bridge-plugin*.tar.gz"))
	if err == nil && len(matches) > 0 {
		sort.Strings(matches)
		return PluginBundle{Path: matches[len(matches)-1], IsArchive: true}, nil
	}

	return PluginBundle{}, fmt.Errorf(
		"directory %s does not contain %s + %s or a vp-mcp-bridge-plugin*.tar.gz archive",
		candidate, PluginXMLFile, PluginJARFile,
	)
}

func isTarGzPath(p string) bool {
	lower := strings.ToLower(p)
	return strings.HasSuffix(lower, ".tar.gz") || strings.HasSuffix(lower, ".tgz")
}

func isRegularFile(p string) bool {
	info, err := os.Stat(p)
	return err == nil && info.Mode().IsRegular()
}

// InstallBundleFiles validates and atomically installs plugin.xml and vp-mcp-bridge.jar
// from bundle into targetDir.
func InstallBundleFiles(bundle PluginBundle, targetDir string) (PluginXMLInfo, error) {
	if !bundle.IsArchive {
		return installFromDir(bundle.Path, targetDir)
	}
	return installFromTarGz(bundle.Path, targetDir)
}

func installFromDir(srcDir, targetDir string) (PluginXMLInfo, error) {
	xmlSrc := filepath.Join(srcDir, PluginXMLFile)
	jarSrc := filepath.Join(srcDir, PluginJARFile)
	if !isRegularFile(xmlSrc) {
		return PluginXMLInfo{}, fmt.Errorf("missing %s in %s", PluginXMLFile, srcDir)
	}
	if !isRegularFile(jarSrc) {
		return PluginXMLInfo{}, fmt.Errorf("missing %s in %s", PluginJARFile, srcDir)
	}

	xmlInfo, err := ReadPluginXMLFile(xmlSrc)
	if err != nil {
		return PluginXMLInfo{}, fmt.Errorf("invalid %s in %s: %w", PluginXMLFile, srcDir, err)
	}
	if err := verifyOptionalCompatibilityManifest(filepath.Join(srcDir, CompatibilityFile), jarSrc); err != nil {
		return PluginXMLInfo{}, err
	}

	if err := os.MkdirAll(targetDir, 0o755); err != nil {
		return PluginXMLInfo{}, fmt.Errorf("create target plugin directory %s: %w", targetDir, err)
	}
	if err := AtomicCopyFile(jarSrc, filepath.Join(targetDir, PluginJARFile), 0o644); err != nil {
		return PluginXMLInfo{}, err
	}
	if err := AtomicCopyFile(xmlSrc, filepath.Join(targetDir, PluginXMLFile), 0o644); err != nil {
		return PluginXMLInfo{}, err
	}
	return xmlInfo, nil
}

func installFromTarGz(archivePath, targetDir string) (PluginXMLInfo, error) {
	// Stage into a temp directory inside targetDir (or validate entries first),
	// then atomically move/write into targetDir so partial/corrupt archives never
	// leave half-installed files.
	f, err := os.Open(archivePath)
	if err != nil {
		return PluginXMLInfo{}, fmt.Errorf("open plugin archive %s: %w", archivePath, err)
	}
	defer f.Close()

	gz, err := gzip.NewReader(f)
	if err != nil {
		return PluginXMLInfo{}, fmt.Errorf("read gzip archive %s: %w", archivePath, err)
	}
	defer gz.Close()

	// Validate archive first and extract required files into a private temp staging dir
	// before touching targetDir.
	stageDir, err := os.MkdirTemp("", "vp-mcp-bridge-stage-*")
	if err != nil {
		return PluginXMLInfo{}, fmt.Errorf("create staging directory: %w", err)
	}
	defer os.RemoveAll(stageDir)

	tr := tar.NewReader(gz)
	var gotXML, gotJAR, gotCompat bool
	for {
		hdr, err := tr.Next()
		if errors.Is(err, io.EOF) {
			break
		}
		if err != nil {
			return PluginXMLInfo{}, fmt.Errorf("read tar archive %s: %w", archivePath, err)
		}

		cleanName, ok := safeArchiveEntryName(hdr.Name)
		if !ok {
			return PluginXMLInfo{}, fmt.Errorf("unsafe path in plugin archive %s: %q", archivePath, hdr.Name)
		}
		if hdr.Typeflag == tar.TypeDir {
			continue
		}

		base := path.Base(cleanName)
		if base != PluginXMLFile && base != PluginJARFile && base != CompatibilityFile {
			continue
		}
		if hdr.Typeflag != tar.TypeReg {
			return PluginXMLInfo{}, fmt.Errorf("plugin archive entry %q must be a regular file", hdr.Name)
		}

		switch base {
		case PluginXMLFile:
			if gotXML {
				return PluginXMLInfo{}, fmt.Errorf("duplicate %s entry in plugin archive %s", PluginXMLFile, archivePath)
			}
			gotXML = true
		case PluginJARFile:
			if gotJAR {
				return PluginXMLInfo{}, fmt.Errorf("duplicate %s entry in plugin archive %s", PluginJARFile, archivePath)
			}
			gotJAR = true
		case CompatibilityFile:
			if gotCompat {
				return PluginXMLInfo{}, fmt.Errorf("duplicate %s entry in plugin archive %s", CompatibilityFile, archivePath)
			}
			gotCompat = true
		}

		isSmallMetadata := base == PluginXMLFile || base == CompatibilityFile
		destStage := filepath.Join(stageDir, base)
		if err := writeLimitedFile(destStage, tr, isSmallMetadata); err != nil {
			return PluginXMLInfo{}, fmt.Errorf("extract %s from %s: %w", base, archivePath, err)
		}
	}

	if !gotXML || !gotJAR {
		return PluginXMLInfo{}, fmt.Errorf(
			"plugin archive %s is incomplete (plugin.xml=%v, vp-mcp-bridge.jar=%v)",
			archivePath, gotXML, gotJAR,
		)
	}

	xmlInfo, err := ReadPluginXMLFile(filepath.Join(stageDir, PluginXMLFile))
	if err != nil {
		return PluginXMLInfo{}, fmt.Errorf("invalid %s in archive %s: %w", PluginXMLFile, archivePath, err)
	}
	if err := verifyOptionalCompatibilityManifest(
		filepath.Join(stageDir, CompatibilityFile),
		filepath.Join(stageDir, PluginJARFile),
	); err != nil {
		return PluginXMLInfo{}, err
	}

	// Atomically replace target files using temp-file + sync + rename in targetDir.
	// Commit vp-mcp-bridge.jar first and plugin.xml last so a failed JAR write never
	// leaves a newer plugin.xml pointing at an older JAR.
	if err := os.MkdirAll(targetDir, 0o755); err != nil {
		return PluginXMLInfo{}, fmt.Errorf("create target plugin directory %s: %w", targetDir, err)
	}
	if err := AtomicCopyFile(filepath.Join(stageDir, PluginJARFile), filepath.Join(targetDir, PluginJARFile), 0o644); err != nil {
		return PluginXMLInfo{}, err
	}
	if err := AtomicCopyFile(filepath.Join(stageDir, PluginXMLFile), filepath.Join(targetDir, PluginXMLFile), 0o644); err != nil {
		return PluginXMLInfo{}, err
	}
	return xmlInfo, nil
}

type compatibilityManifest struct {
	PluginVersion string `json:"plugin_version"`
	MinVPVersion  string `json:"min_vp_version"`
	JarSHA256     string `json:"jar_sha256"`
}

func verifyOptionalCompatibilityManifest(compatPath, jarPath string) error {
	info, err := os.Lstat(compatPath)
	if errors.Is(err, os.ErrNotExist) {
		return nil
	}
	if err != nil {
		return fmt.Errorf("stat %s: %w", compatPath, err)
	}
	if !info.Mode().IsRegular() {
		return fmt.Errorf("%s must be a regular file", compatPath)
	}

	f, err := os.Open(compatPath)
	if err != nil {
		return fmt.Errorf("open %s: %w", compatPath, err)
	}
	defer f.Close()

	var manifest compatibilityManifest
	dec := json.NewDecoder(io.LimitReader(f, 1<<20))
	if err := dec.Decode(&manifest); err != nil {
		return fmt.Errorf("parse %s: %w", compatPath, err)
	}

	expectedHash := strings.ToLower(strings.TrimSpace(manifest.JarSHA256))
	if expectedHash == "" {
		return nil
	}

	actualHash, err := sha256FileHex(jarPath)
	if err != nil {
		return fmt.Errorf("compute SHA-256 of %s: %w", jarPath, err)
	}
	if actualHash != expectedHash {
		return fmt.Errorf(
			"%s jar_sha256 mismatch against %s: got %s, expected %s",
			PluginJARFile, CompatibilityFile, actualHash, expectedHash,
		)
	}
	return nil
}

func sha256FileHex(filePath string) (string, error) {
	f, err := os.Open(filePath)
	if err != nil {
		return "", err
	}
	defer f.Close()

	h := sha256.New()
	if _, err := io.Copy(h, f); err != nil {
		return "", err
	}
	return hex.EncodeToString(h.Sum(nil)), nil
}

func safeArchiveEntryName(name string) (string, bool) {
	if strings.Contains(name, "\\") {
		return "", false
	}
	trimmed := strings.TrimPrefix(name, "./")
	if trimmed == "" || trimmed == "." {
		return ".", true
	}
	if strings.HasPrefix(trimmed, "/") {
		return "", false
	}
	cleaned := path.Clean(trimmed)
	if cleaned == ".." || strings.HasPrefix(cleaned, "../") || strings.HasPrefix(cleaned, "/") {
		return "", false
	}
	return cleaned, true
}

func writeLimitedFile(dest string, r io.Reader, isXML bool) error {
	var maxBytes int64 = 100 << 20 // 100 MiB safety cap for shaded JAR
	if isXML {
		maxBytes = 1 << 20 // 1 MiB safety cap for plugin.xml
	}
	f, err := os.OpenFile(dest, os.O_CREATE|os.O_WRONLY|os.O_TRUNC, 0o644)
	if err != nil {
		return err
	}
	n, err := io.Copy(f, io.LimitReader(r, maxBytes+1))
	closeErr := f.Close()
	if err != nil {
		return err
	}
	if closeErr != nil {
		return closeErr
	}
	if n > maxBytes {
		return fmt.Errorf("file exceeds safety limit (%d bytes)", maxBytes)
	}
	return nil
}
