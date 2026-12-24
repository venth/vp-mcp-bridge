package e2e

import (
	"fmt"
	"os"
	"path/filepath"
	"runtime"
	"strings"
)

// VPLayout describes the resolved Visual Paradigm installation paths required
// to launch the headless Visual Paradigm CLI.
type VPLayout struct {
	HomeDir string
	BinDir  string
	JavaBin string
}

// VPLayoutOptions configures Visual Paradigm installation discovery.
type VPLayoutOptions struct {
	// GOOS overrides runtime.GOOS for platform-specific layout discovery.
	GOOS string
	// Getenv looks up environment variables (defaults to os.Getenv).
	Getenv func(string) string
	// UserHomeDir returns the current user's home directory (defaults to os.UserHomeDir).
	UserHomeDir func() (string, error)
	// SearchGlobs optionally overrides the default auto-discovery glob patterns.
	SearchGlobs []string
}

// ResolveVPLayoutFromEnv resolves the Visual Paradigm installation layout using
// the current host OS and process environment variables.
func ResolveVPLayoutFromEnv() (VPLayout, error) {
	return ResolveVPLayout(VPLayoutOptions{
		GOOS:        runtime.GOOS,
		Getenv:      os.Getenv,
		UserHomeDir: os.UserHomeDir,
	})
}

// ResolveVPLayout resolves the Visual Paradigm home directory, bin directory,
// and Java executable path based on environment variables, GOOS, and directory
// layout.
//
// Supported environment variables:
//   - VP_HOME (fallback: VP_E2E_VP_APP, VP_APP_DIR)
//   - VP_JAVA_BIN (fallback: VP_E2E_JAVA_BIN)
func ResolveVPLayout(opts VPLayoutOptions) (VPLayout, error) {
	goos := strings.ToLower(strings.TrimSpace(opts.GOOS))
	if goos == "" {
		goos = runtime.GOOS
	}
	getenv := opts.Getenv
	if getenv == nil {
		getenv = os.Getenv
	}
	userHomeDir := opts.UserHomeDir
	if userHomeDir == nil {
		userHomeDir = os.UserHomeDir
	}

	homeDir, err := resolveVPHomeDir(goos, getenv, userHomeDir, opts.SearchGlobs)
	if err != nil {
		return VPLayout{}, err
	}

	binCandidates, javaCandidates := layoutCandidates(goos, homeDir)

	binDir, err := firstExistingDir(binCandidates)
	if err != nil {
		return VPLayout{}, fmt.Errorf(
			"Visual Paradigm bin directory not found inside %q (checked %s); verify VP_HOME points to a valid Visual Paradigm installation",
			homeDir,
			strings.Join(binCandidates, ", "),
		)
	}

	javaBin, err := resolveVPJavaBin(homeDir, getenv, javaCandidates)
	if err != nil {
		return VPLayout{}, err
	}

	return VPLayout{
		HomeDir: homeDir,
		BinDir:  binDir,
		JavaBin: javaBin,
	}, nil
}

func resolveVPHomeDir(
	goos string,
	getenv func(string) string,
	userHomeDir func() (string, error),
	searchGlobs []string,
) (string, error) {
	envOrder := []string{"VP_HOME", "VP_E2E_VP_APP", "VP_APP_DIR"}
	for _, envName := range envOrder {
		if explicit := strings.TrimSpace(getenv(envName)); explicit != "" {
			info, err := os.Stat(explicit)
			if err != nil {
				return "", fmt.Errorf("%s %q not found: %w", envName, explicit, err)
			}
			if !info.IsDir() {
				return "", fmt.Errorf("%s %q must be a directory", envName, explicit)
			}
			return filepath.Clean(explicit), nil
		}
	}

	patterns := searchGlobs
	if len(patterns) == 0 {
		patterns = defaultSearchGlobs(goos, userHomeDir)
	}

	for _, pattern := range patterns {
		matches, err := filepath.Glob(pattern)
		if err != nil {
			continue
		}
		for _, match := range matches {
			if info, statErr := os.Stat(match); statErr == nil && info.IsDir() {
				return filepath.Clean(match), nil
			}
		}
	}

	if len(patterns) == 0 {
		return "", fmt.Errorf(
			"Visual Paradigm installation not found (no default search paths for GOOS=%q); set VP_HOME to your Visual Paradigm installation directory",
			goos,
		)
	}
	return "", fmt.Errorf(
		"Visual Paradigm installation not found (searched %s); set VP_HOME to your Visual Paradigm installation directory",
		strings.Join(patterns, ", "),
	)
}

func defaultSearchGlobs(goos string, userHomeDir func() (string, error)) []string {
	switch goos {
	case "darwin":
		return []string{"/Applications/Visual Paradigm*.app"}
	case "linux":
		patterns := []string{
			"/opt/Visual_Paradigm*",
			"/usr/local/Visual_Paradigm*",
		}
		if home, err := userHomeDir(); err == nil && strings.TrimSpace(home) != "" {
			patterns = append(patterns, filepath.Join(home, "Visual_Paradigm*"))
		}
		return patterns
	default:
		return nil
	}
}

func layoutCandidates(goos, homeDir string) (binCandidates []string, javaCandidates []string) {
	macBins := []string{
		filepath.Join(homeDir, "Contents", "Resources", "app", "bin"),
	}
	macJavas := []string{
		filepath.Join(homeDir, "Contents", "Resources", "jre.bundle", "Contents", "Home", "bin", "java"),
		filepath.Join(homeDir, "Contents", "Resources", "jre.bundle", "Contents", "Home", "jre", "bin", "java"),
		filepath.Join(homeDir, "Contents", "Resources", "jre", "bin", "java"),
		filepath.Join(homeDir, "Contents", "Resources", "app", "jre", "bin", "java"),
	}

	linuxBins := []string{
		filepath.Join(homeDir, "bin"),
		filepath.Join(homeDir, "Application", "bin"),
	}
	linuxJavas := []string{
		filepath.Join(homeDir, "jre", "bin", "java"),
		filepath.Join(homeDir, "Application", "jre", "bin", "java"),
	}

	isMacBundle := strings.HasSuffix(strings.ToLower(homeDir), ".app")
	if !isMacBundle {
		if info, err := os.Stat(filepath.Join(homeDir, "Contents", "Resources")); err == nil && info.IsDir() {
			isMacBundle = true
		}
	}

	if isMacBundle {
		return macBins, macJavas
	}
	if goos == "darwin" {
		return append(macBins, linuxBins...), append(macJavas, linuxJavas...)
	}
	return linuxBins, linuxJavas
}

func resolveVPJavaBin(homeDir string, getenv func(string) string, candidates []string) (string, error) {
	envOrder := []string{"VP_JAVA_BIN", "VP_E2E_JAVA_BIN"}
	for _, envName := range envOrder {
		if explicit := strings.TrimSpace(getenv(envName)); explicit != "" {
			info, err := os.Stat(explicit)
			if err != nil {
				return "", fmt.Errorf("%s %q not found: %w", envName, explicit, err)
			}
			if info.IsDir() {
				return "", fmt.Errorf("%s %q points to a directory, expected a java executable", envName, explicit)
			}
			return filepath.Clean(explicit), nil
		}
	}

	for _, candidate := range candidates {
		if info, err := os.Stat(candidate); err == nil && !info.IsDir() {
			return candidate, nil
		}
	}

	return "", fmt.Errorf(
		"Visual Paradigm bundled Java binary not found inside %q (checked %s); set VP_JAVA_BIN to a Java executable or verify VP_HOME",
		homeDir,
		strings.Join(candidates, ", "),
	)
}

func firstExistingDir(candidates []string) (string, error) {
	for _, candidate := range candidates {
		if info, err := os.Stat(candidate); err == nil && info.IsDir() {
			return candidate, nil
		}
	}
	return "", os.ErrNotExist
}
