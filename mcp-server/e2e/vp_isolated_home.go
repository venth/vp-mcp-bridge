package e2e

import (
	"errors"
	"fmt"
	"io"
	"os"
	"path/filepath"
	"runtime"
	"strings"
)

const (
	// EnvPluginJAR optionally overrides the path to the built vp-mcp-bridge.jar
	// staged into the isolated headless E2E user.home.
	EnvPluginJAR = "VP_E2E_PLUGIN_JAR"
	// EnvPluginXML optionally overrides the path to plugin.xml staged into the
	// isolated headless E2E user.home.
	EnvPluginXML = "VP_E2E_PLUGIN_XML"

	pluginDirName = "vp-mcp-bridge"
	pluginJARName = "vp-mcp-bridge.jar"
	pluginXMLName = "plugin.xml"
	vpUserDirName = "VisualParadigm"
	defaultJARRel = "target/vp-mcp-bridge.jar"
	defaultXMLRel = "plugin.xml"
)

// isolatedVPExcludedEntries lists top-level entries inside the real Visual
// Paradigm user directory that must never be symlinked into the temporary
// headless E2E user.home.
var isolatedVPExcludedEntries = map[string]struct{}{
	"plugins":      {},
	"ws":           {},
	"vp.log":       {},
	"tmp":          {},
	"browser-logs": {},
}

// IsolatedVPHome describes a staged temporary user.home directory for headless
// Visual Paradigm E2E runs.
type IsolatedVPHome struct {
	TempHome        string
	TempVPUserDir   string
	StagedPluginDir string
	SourcePluginJAR string
	SourcePluginXML string
	XDGConfigHome   string
}

// IsolatedVPHomeOptions configures staging of an isolated Visual Paradigm
// user.home directory.
type IsolatedVPHomeOptions struct {
	// GOOS overrides runtime.GOOS for platform-specific user dir resolution.
	GOOS string
	// TempHome is the root temporary directory to pass as -Duser.home.
	TempHome string
	// RepoRoot is the repository root used to locate default plugin.xml and target/vp-mcp-bridge.jar.
	RepoRoot string
	// Getenv looks up environment variables (defaults to os.Getenv).
	Getenv func(string) string
	// UserHomeDir returns the real user's home directory (defaults to os.UserHomeDir).
	UserHomeDir func() (string, error)
}

// StageIsolatedVPHome creates an isolated Visual Paradigm user directory inside
// opts.TempHome, stages the freshly built plugin JAR and plugin.xml into its
// plugins/vp-mcp-bridge/ folder, and symlinks non-plugin config/license entries
// from the real user's Visual Paradigm directory so the active VP edition is
// preserved without touching the live GUI plugin or workspace.
func StageIsolatedVPHome(opts IsolatedVPHomeOptions) (IsolatedVPHome, error) {
	goos := strings.ToLower(strings.TrimSpace(opts.GOOS))
	if goos == "" {
		goos = runtime.GOOS
	}
	if strings.TrimSpace(opts.TempHome) == "" {
		return IsolatedVPHome{}, errors.New("TempHome is required to stage isolated VP user.home")
	}
	getenv := opts.Getenv
	if getenv == nil {
		getenv = os.Getenv
	}
	userHomeDir := opts.UserHomeDir
	if userHomeDir == nil {
		userHomeDir = os.UserHomeDir
	}

	pluginJAR, err := resolvePluginArtifact(
		getenv(EnvPluginJAR),
		opts.RepoRoot,
		defaultJARRel,
		EnvPluginJAR,
		"build the plugin JAR first with: ./mvnw -B -q package -DskipTests",
	)
	if err != nil {
		return IsolatedVPHome{}, err
	}
	pluginXML, err := resolvePluginArtifact(
		getenv(EnvPluginXML),
		opts.RepoRoot,
		defaultXMLRel,
		EnvPluginXML,
		"verify plugin.xml exists at the repository root",
	)
	if err != nil {
		return IsolatedVPHome{}, err
	}

	tempHome, err := filepath.Abs(opts.TempHome)
	if err != nil {
		return IsolatedVPHome{}, fmt.Errorf("resolve TempHome %q: %w", opts.TempHome, err)
	}

	tempVPUserDir, xdgConfigHome, err := vpUserDirForHome(goos, tempHome, "")
	if err != nil {
		return IsolatedVPHome{}, err
	}

	stagedPluginDir := filepath.Join(tempVPUserDir, "plugins", pluginDirName)
	if err := os.MkdirAll(stagedPluginDir, 0o755); err != nil {
		return IsolatedVPHome{}, fmt.Errorf("create staged plugin dir %q: %w", stagedPluginDir, err)
	}

	if err := copyRegularFile(pluginXML, filepath.Join(stagedPluginDir, pluginXMLName)); err != nil {
		return IsolatedVPHome{}, fmt.Errorf("stage %s: %w", pluginXMLName, err)
	}
	if err := copyRegularFile(pluginJAR, filepath.Join(stagedPluginDir, pluginJARName)); err != nil {
		return IsolatedVPHome{}, fmt.Errorf("stage %s: %w", pluginJARName, err)
	}

	if realHome, err := userHomeDir(); err == nil && strings.TrimSpace(realHome) != "" {
		realVPUserDir, _, dirErr := vpUserDirForHome(goos, realHome, getenv("XDG_CONFIG_HOME"))
		if dirErr == nil {
			if err := linkVPConfigEntries(realVPUserDir, tempVPUserDir); err != nil {
				return IsolatedVPHome{}, err
			}
		}
	}

	return IsolatedVPHome{
		TempHome:        tempHome,
		TempVPUserDir:   tempVPUserDir,
		StagedPluginDir: stagedPluginDir,
		SourcePluginJAR: pluginJAR,
		SourcePluginXML: pluginXML,
		XDGConfigHome:   xdgConfigHome,
	}, nil
}

func resolvePluginArtifact(explicit, repoRoot, relPath, envName, hint string) (string, error) {
	candidate := strings.TrimSpace(explicit)
	if candidate == "" {
		if strings.TrimSpace(repoRoot) == "" {
			return "", fmt.Errorf("%s is not set and repository root is empty (%s)", envName, hint)
		}
		candidate = filepath.Join(repoRoot, filepath.FromSlash(relPath))
	}

	abs, err := filepath.Abs(candidate)
	if err != nil {
		return "", fmt.Errorf("resolve %s (%q): %w", envName, candidate, err)
	}
	info, err := os.Stat(abs)
	if err != nil {
		if errors.Is(err, os.ErrNotExist) {
			return "", fmt.Errorf("missing %s at %q (%s)", filepath.Base(relPath), abs, hint)
		}
		return "", fmt.Errorf("stat %q: %w", abs, err)
	}
	if info.IsDir() {
		return "", fmt.Errorf("expected file for %s, got directory %q", filepath.Base(relPath), abs)
	}
	return abs, nil
}

func vpUserDirForHome(goos, homeDir, xdgConfigHome string) (vpUserDir string, resolvedXDG string, err error) {
	switch goos {
	case "darwin":
		return filepath.Join(homeDir, "Library", "Application Support", vpUserDirName), "", nil
	case "linux":
		cfgBase := strings.TrimSpace(xdgConfigHome)
		if cfgBase == "" {
			cfgBase = filepath.Join(homeDir, ".config")
		}
		return filepath.Join(cfgBase, vpUserDirName), cfgBase, nil
	case "windows":
		return filepath.Join(homeDir, "AppData", "Roaming", vpUserDirName), "", nil
	default:
		return "", "", fmt.Errorf("unsupported GOOS %q for Visual Paradigm user directory isolation", goos)
	}
}

func linkVPConfigEntries(realVPUserDir, tempVPUserDir string) error {
	entries, err := os.ReadDir(realVPUserDir)
	if err != nil {
		if errors.Is(err, os.ErrNotExist) {
			return nil
		}
		return fmt.Errorf("read real Visual Paradigm user dir %q: %w", realVPUserDir, err)
	}

	for _, entry := range entries {
		name := entry.Name()
		if _, excluded := isolatedVPExcludedEntries[name]; excluded {
			continue
		}
		srcPath := filepath.Join(realVPUserDir, name)
		dstPath := filepath.Join(tempVPUserDir, name)
		if err := os.Symlink(srcPath, dstPath); err != nil {
			return fmt.Errorf("symlink VP config entry %q -> %q: %w", dstPath, srcPath, err)
		}
	}
	return nil
}

func copyRegularFile(src, dst string) error {
	in, err := os.Open(src)
	if err != nil {
		return err
	}
	defer in.Close()

	out, err := os.Create(dst)
	if err != nil {
		return err
	}
	defer out.Close()

	if _, err := io.Copy(out, in); err != nil {
		return err
	}
	return out.Sync()
}
