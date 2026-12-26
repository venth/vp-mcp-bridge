package cli

import (
	"fmt"
	"io"
	"net/http"
	"os"
	"path/filepath"
	"runtime"
	"strings"
	"time"

	"github.com/venth/vp-mcp-bridge/mcp-server/internal/vpclient"
)

const (
	// PluginDirName is the folder name inside Visual Paradigm's user plugins directory.
	PluginDirName = "vp-mcp-bridge"
	// PluginXMLFile is the Visual Paradigm plugin descriptor filename.
	PluginXMLFile = "plugin.xml"
	// PluginJARFile is the shaded plugin JAR filename.
	PluginJARFile = "vp-mcp-bridge.jar"
	// CompatibilityFile is the optional release metadata filename inside plugin bundles.
	CompatibilityFile = "compatibility.json"

	// EnvPluginArchive overrides the plugin bundle archive or directory location.
	EnvPluginArchive = "VP_MCP_PLUGIN_ARCHIVE"
	// EnvPluginsDir overrides the Visual Paradigm user plugins directory.
	EnvPluginsDir = "VP_PLUGINS_DIR"
	// EnvVPHome overrides the Visual Paradigm installation directory.
	EnvVPHome = "VP_HOME"

	// MinVPVersion is the minimum supported Visual Paradigm version.
	MinVPVersion = "18.1"
)

// Env holds injectable OS and I/O dependencies for CLI subcommands.
type Env struct {
	GOOS            string
	Executable      func() (string, error)
	UserHomeDir     func() (string, error)
	Getenv          func(string) string
	Glob            func(string) ([]string, error)
	Stdout          io.Writer
	Stderr          io.Writer
	NewBridgeClient func(baseURL string) (*vpclient.Client, error)
}

// DefaultEnv returns an Env wired to the real operating system and standard streams.
func DefaultEnv() *Env {
	return &Env{
		GOOS:        runtime.GOOS,
		Executable:  os.Executable,
		UserHomeDir: os.UserHomeDir,
		Getenv:      os.Getenv,
		Glob:        filepath.Glob,
		Stdout:      os.Stdout,
		Stderr:      os.Stderr,
		NewBridgeClient: func(baseURL string) (*vpclient.Client, error) {
			return vpclient.NewClient(baseURL, &http.Client{Timeout: 3 * time.Second})
		},
	}
}

func (e *Env) normalize() *Env {
	if e == nil {
		return DefaultEnv()
	}
	cp := *e
	if cp.GOOS == "" {
		cp.GOOS = runtime.GOOS
	}
	if cp.Executable == nil {
		cp.Executable = os.Executable
	}
	if cp.UserHomeDir == nil {
		cp.UserHomeDir = os.UserHomeDir
	}
	if cp.Getenv == nil {
		cp.Getenv = os.Getenv
	}
	if cp.Glob == nil {
		cp.Glob = filepath.Glob
	}
	if cp.Stdout == nil {
		cp.Stdout = os.Stdout
	}
	if cp.Stderr == nil {
		cp.Stderr = os.Stderr
	}
	if cp.NewBridgeClient == nil {
		cp.NewBridgeClient = func(baseURL string) (*vpclient.Client, error) {
			return vpclient.NewClient(baseURL, &http.Client{Timeout: 3 * time.Second})
		}
	}
	return &cp
}

// ResolvePluginTargetDir returns the target directory for the vp-mcp-bridge plugin files.
// If pluginsDirFlag (or VP_PLUGINS_DIR) is set, it is treated as the Visual Paradigm plugins
// root directory unless its basename is already "vp-mcp-bridge".
func (e *Env) ResolvePluginTargetDir(pluginsDirFlag string) (string, error) {
	explicit := strings.TrimSpace(pluginsDirFlag)
	if explicit == "" {
		explicit = strings.TrimSpace(e.Getenv(EnvPluginsDir))
	}
	if explicit != "" {
		cleaned := filepath.Clean(explicit)
		if filepath.Base(cleaned) == PluginDirName {
			return cleaned, nil
		}
		return filepath.Join(cleaned, PluginDirName), nil
	}

	home, err := e.UserHomeDir()
	if err != nil || strings.TrimSpace(home) == "" {
		return "", fmt.Errorf("cannot determine user home directory; specify --plugins-dir")
	}

	switch e.GOOS {
	case "darwin":
		return filepath.Join(home, "Library", "Application Support", "VisualParadigm", "plugins", PluginDirName), nil
	case "linux":
		xdg := strings.TrimSpace(e.Getenv("XDG_CONFIG_HOME"))
		if xdg == "" {
			xdg = filepath.Join(home, ".config")
		}
		return filepath.Join(xdg, "VisualParadigm", "plugins", PluginDirName), nil
	default:
		return "", fmt.Errorf("unsupported OS %q for default plugins directory; specify --plugins-dir", e.GOOS)
	}
}
