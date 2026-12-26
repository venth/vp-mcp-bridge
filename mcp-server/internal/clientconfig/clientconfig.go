package clientconfig

import (
	"bytes"
	"encoding/json"
	"fmt"
	"io"
	"net/url"
	"os"
	"path"
	"path/filepath"
	"reflect"
	"strings"

	"github.com/venth/vp-mcp-bridge/mcp-server/internal/fsutil"
	"github.com/venth/vp-mcp-bridge/mcp-server/internal/vpclient"
)

const (
	// ServerName is the key inserted under "mcpServers" in client config files.
	ServerName = "vp-mcp-bridge"

	// ClientAntigravity configures Google Antigravity.
	ClientAntigravity = "antigravity"
	// ClientClaudeDesktop configures Claude Desktop.
	ClientClaudeDesktop = "claude-desktop"
	// ClientClaudeCode configures Claude Code.
	ClientClaudeCode = "claude-code"
	// ClientCursor configures Cursor.
	ClientCursor = "cursor"
)

// SupportedClients lists all client identifiers accepted by configure-client.
var SupportedClients = []string{
	ClientAntigravity,
	ClientClaudeDesktop,
	ClientClaudeCode,
	ClientCursor,
}

// MergeStatus describes the outcome of merging the vp-mcp-bridge entry into a client config.
type MergeStatus string

const (
	// StatusCreate indicates the config file does not exist yet and will be created.
	StatusCreate MergeStatus = "create"
	// StatusUpdate indicates an existing config file will be updated.
	StatusUpdate MergeStatus = "update"
	// StatusUnchanged indicates an existing config file already matches semantically.
	StatusUnchanged MergeStatus = "unchanged"
)

// PathEnv holds injectable OS environment inputs for ResolveConfigPath.
type PathEnv struct {
	GOOS            string
	HomeDir         string
	AppData         string // Windows %APPDATA%
	ClaudeConfigDir string // $CLAUDE_CONFIG_DIR
	WorkDir         string // optional; defaults to os.Getwd() for relative --config-path
}

// ServerEntry represents the vp-mcp-bridge entry under "mcpServers".
type ServerEntry struct {
	Command string            `json:"command"`
	Args    []string          `json:"args,omitempty"`
	Env     map[string]string `json:"env,omitempty"`
}

// MergeResult contains the merge status and formatted JSON document (2-space indent + trailing newline).
type MergeResult struct {
	Status MergeStatus
	JSON   []byte
}

// ApplyOptions configures Apply.
type ApplyOptions struct {
	Client     string
	ConfigPath string
	Entry      ServerEntry
	DryRun     bool
}

// ApplyResult summarizes an Apply invocation.
type ApplyResult struct {
	Client     string
	ConfigPath string
	Entry      ServerEntry
	Status     MergeStatus
	JSON       []byte
}

// IsSupportedClient returns true if client is one of SupportedClients.
func IsSupportedClient(client string) bool {
	for _, c := range SupportedClients {
		if client == c {
			return true
		}
	}
	return false
}

// ValidateBridgeURL validates that raw is an http:// or https:// URL with a non-empty host
// and returns it with trailing slashes trimmed.
func ValidateBridgeURL(raw string) (string, error) {
	trimmed := strings.TrimSpace(raw)
	if trimmed == "" {
		return "", fmt.Errorf("bridge URL must not be empty")
	}
	parsed, err := url.Parse(trimmed)
	if err != nil {
		return "", fmt.Errorf("invalid bridge URL %q: %w", raw, err)
	}
	scheme := strings.ToLower(parsed.Scheme)
	if (scheme != "http" && scheme != "https") || parsed.Host == "" || parsed.Hostname() == "" {
		return "", fmt.Errorf("invalid bridge URL %q: expected http:// or https:// URL with non-empty host", raw)
	}
	return strings.TrimRight(trimmed, "/"), nil
}

// ResolveExecutablePath returns the absolute, cleaned executable path without resolving symlinks.
// Preserving symlinks keeps Homebrew paths (such as /opt/homebrew/bin/vp-mcp-bridge) stable
// across upgrades while still working in GUI clients launched without Homebrew in PATH.
func ResolveExecutablePath(executableFn func() (string, error)) (string, error) {
	if executableFn == nil {
		executableFn = os.Executable
	}
	raw, err := executableFn()
	if err != nil {
		return "", fmt.Errorf("resolve executable path: %w", err)
	}
	trimmed := strings.TrimSpace(raw)
	if trimmed == "" {
		return "", fmt.Errorf("resolve executable path: empty path returned")
	}
	abs, err := filepath.Abs(trimmed)
	if err != nil {
		return "", fmt.Errorf("resolve absolute executable path for %q: %w", trimmed, err)
	}
	return filepath.Clean(abs), nil
}

// BuildServerEntry constructs a validated ServerEntry for vp-mcp-bridge.
func BuildServerEntry(commandPath, bridgeURL string, readOnly bool) (ServerEntry, error) {
	cmd := strings.TrimSpace(commandPath)
	if cmd == "" {
		return ServerEntry{}, fmt.Errorf("command path must not be empty")
	}
	normalizedURL, err := ValidateBridgeURL(bridgeURL)
	if err != nil {
		return ServerEntry{}, err
	}
	entry := ServerEntry{
		Command: cmd,
		Env: map[string]string{
			vpclient.EnvBridgeURL: normalizedURL,
		},
	}
	if readOnly {
		entry.Args = []string{"--read-only"}
	}
	return entry, nil
}

// FormatSnippet renders a standalone mcpServers JSON document containing entry,
// indented with 2 spaces, without HTML escaping, and ending with a newline.
func FormatSnippet(entry ServerEntry) ([]byte, error) {
	doc := map[string]any{
		"mcpServers": map[string]ServerEntry{
			ServerName: entry,
		},
	}
	return marshalPretty(doc)
}

// ResolveConfigPath resolves the target MCP config file path for client.
func ResolveConfigPath(client, overridePath string, env PathEnv) (string, error) {
	if !IsSupportedClient(client) {
		return "", fmt.Errorf("unsupported client %q (expected one of: %s)", client, strings.Join(SupportedClients, ", "))
	}

	if override := strings.TrimSpace(overridePath); override != "" {
		expanded, err := expandTilde(override, env.HomeDir, env.GOOS)
		if err != nil {
			return "", err
		}
		if !isOSPathAbs(expanded, env.GOOS) {
			workDir := strings.TrimSpace(env.WorkDir)
			if workDir == "" {
				wd, wdErr := os.Getwd()
				if wdErr != nil {
					return "", fmt.Errorf("resolve relative config path %q: %w", overridePath, wdErr)
				}
				workDir = wd
			}
			return cleanOSPath(joinOSPath(env.GOOS, workDir, expanded), env.GOOS), nil
		}
		return cleanOSPath(expanded, env.GOOS), nil
	}

	switch client {
	case ClientAntigravity:
		home, err := requireHomeDir(env.HomeDir)
		if err != nil {
			return "", err
		}
		return joinOSPath(env.GOOS, home, ".gemini", "config", "mcp_config.json"), nil

	case ClientClaudeDesktop:
		switch env.GOOS {
		case "darwin":
			home, err := requireHomeDir(env.HomeDir)
			if err != nil {
				return "", err
			}
			return joinOSPath(env.GOOS, home, "Library", "Application Support", "Claude", "claude_desktop_config.json"), nil
		case "linux":
			home, err := requireHomeDir(env.HomeDir)
			if err != nil {
				return "", err
			}
			return joinOSPath(env.GOOS, home, ".config", "Claude", "claude_desktop_config.json"), nil
		case "windows":
			appData := strings.TrimSpace(env.AppData)
			if appData == "" {
				return "", fmt.Errorf("APPDATA environment variable is not set; specify --config-path")
			}
			return joinOSPath(env.GOOS, appData, "Claude", "claude_desktop_config.json"), nil
		default:
			return "", fmt.Errorf("unsupported OS %q for claude-desktop default config path; specify --config-path", env.GOOS)
		}

	case ClientClaudeCode:
		if cfgDir := strings.TrimSpace(env.ClaudeConfigDir); cfgDir != "" {
			expanded, err := expandTilde(cfgDir, env.HomeDir, env.GOOS)
			if err != nil {
				return "", err
			}
			return joinOSPath(env.GOOS, expanded, ".claude.json"), nil
		}
		home, err := requireHomeDir(env.HomeDir)
		if err != nil {
			return "", err
		}
		return joinOSPath(env.GOOS, home, ".claude.json"), nil

	case ClientCursor:
		home, err := requireHomeDir(env.HomeDir)
		if err != nil {
			return "", err
		}
		return joinOSPath(env.GOOS, home, ".cursor", "mcp.json"), nil

	default:
		return "", fmt.Errorf("unsupported client %q", client)
	}
}

// MergeServerConfig non-destructively merges entry into mcpServers["vp-mcp-bridge"].
// Unrelated top-level keys and sibling mcpServers entries are preserved untouched.
func MergeServerConfig(existing []byte, fileExists bool, entry ServerEntry) (MergeResult, error) {
	if !fileExists {
		out, err := FormatSnippet(entry)
		if err != nil {
			return MergeResult{}, err
		}
		return MergeResult{Status: StatusCreate, JSON: out}, nil
	}

	var rawRoot json.RawMessage
	if err := json.Unmarshal(existing, &rawRoot); err != nil {
		return MergeResult{}, fmt.Errorf("parse existing config JSON: %w", err)
	}
	trimmedRoot := bytes.TrimSpace(rawRoot)
	if len(trimmedRoot) == 0 || trimmedRoot[0] != '{' {
		return MergeResult{}, fmt.Errorf("existing config JSON root must be an object")
	}

	root := make(map[string]json.RawMessage)
	if err := json.Unmarshal(trimmedRoot, &root); err != nil {
		return MergeResult{}, fmt.Errorf("parse existing config object: %w", err)
	}

	servers := make(map[string]json.RawMessage)
	if rawServers, ok := root["mcpServers"]; ok {
		trimmedServers := bytes.TrimSpace(rawServers)
		if len(trimmedServers) == 0 {
			return MergeResult{}, fmt.Errorf("existing config \"mcpServers\" must be a JSON object or null")
		}
		if !bytes.Equal(trimmedServers, []byte("null")) {
			if trimmedServers[0] != '{' {
				return MergeResult{}, fmt.Errorf("existing config \"mcpServers\" must be a JSON object or null")
			}
			if err := json.Unmarshal(trimmedServers, &servers); err != nil {
				return MergeResult{}, fmt.Errorf("parse existing \"mcpServers\" object: %w", err)
			}
		}
	}

	entryRaw, err := marshalCompact(entry)
	if err != nil {
		return MergeResult{}, fmt.Errorf("marshal server entry: %w", err)
	}
	servers[ServerName] = entryRaw

	serversRaw, err := marshalCompact(servers)
	if err != nil {
		return MergeResult{}, fmt.Errorf("marshal mcpServers object: %w", err)
	}
	root["mcpServers"] = serversRaw

	out, err := marshalPretty(root)
	if err != nil {
		return MergeResult{}, fmt.Errorf("marshal merged config: %w", err)
	}

	status := StatusUpdate
	if bytes.Equal(existing, out) || semanticallyEqualJSON(existing, out) {
		status = StatusUnchanged
	}
	return MergeResult{Status: status, JSON: out}, nil
}

// Apply reads any existing config file at opts.ConfigPath, merges opts.Entry, and
// atomically writes the result unless opts.DryRun is true or the config is unchanged.
func Apply(opts ApplyOptions) (ApplyResult, error) {
	var (
		existing   []byte
		fileExists bool
		mode       os.FileMode = 0o600
	)

	info, err := os.Stat(opts.ConfigPath)
	switch {
	case err == nil:
		if info.IsDir() {
			return ApplyResult{}, fmt.Errorf("config path %s is a directory", opts.ConfigPath)
		}
		fileExists = true
		mode = info.Mode().Perm()
		existing, err = os.ReadFile(opts.ConfigPath)
		if err != nil {
			return ApplyResult{}, fmt.Errorf("read existing config %s: %w", opts.ConfigPath, err)
		}
	case os.IsNotExist(err):
		fileExists = false
	default:
		return ApplyResult{}, fmt.Errorf("stat config %s: %w", opts.ConfigPath, err)
	}

	mergeRes, err := MergeServerConfig(existing, fileExists, opts.Entry)
	if err != nil {
		return ApplyResult{}, err
	}

	if !opts.DryRun && mergeRes.Status != StatusUnchanged {
		writePath, err := resolveWriteTarget(opts.ConfigPath)
		if err != nil {
			return ApplyResult{}, err
		}
		dir := filepath.Dir(writePath)
		if err := os.MkdirAll(dir, 0o755); err != nil {
			return ApplyResult{}, fmt.Errorf("create config directory %s: %w", dir, err)
		}
		if err := fsutil.AtomicWriteFile(writePath, mode, func(w io.Writer) error {
			_, writeErr := w.Write(mergeRes.JSON)
			return writeErr
		}); err != nil {
			return ApplyResult{}, err
		}
	}

	return ApplyResult{
		Client:     opts.Client,
		ConfigPath: opts.ConfigPath,
		Entry:      opts.Entry,
		Status:     mergeRes.Status,
		JSON:       mergeRes.JSON,
	}, nil
}

func resolveWriteTarget(configPath string) (string, error) {
	linfo, err := os.Lstat(configPath)
	if err != nil {
		if os.IsNotExist(err) {
			return configPath, nil
		}
		return "", fmt.Errorf("lstat config %s: %w", configPath, err)
	}
	if linfo.Mode()&os.ModeSymlink == 0 {
		return configPath, nil
	}
	resolved, err := filepath.EvalSymlinks(configPath)
	if err == nil {
		return resolved, nil
	}
	if !os.IsNotExist(err) {
		return "", fmt.Errorf("resolve symlink %s: %w", configPath, err)
	}
	linkTarget, readErr := os.Readlink(configPath)
	if readErr != nil {
		return "", fmt.Errorf("read symlink %s: %w", configPath, readErr)
	}
	if !filepath.IsAbs(linkTarget) {
		linkTarget = filepath.Join(filepath.Dir(configPath), linkTarget)
	}
	return filepath.Clean(linkTarget), nil
}

func marshalPretty(v any) ([]byte, error) {
	var buf bytes.Buffer
	enc := json.NewEncoder(&buf)
	enc.SetEscapeHTML(false)
	enc.SetIndent("", "  ")
	if err := enc.Encode(v); err != nil {
		return nil, err
	}
	return buf.Bytes(), nil
}

func marshalCompact(v any) ([]byte, error) {
	var buf bytes.Buffer
	enc := json.NewEncoder(&buf)
	enc.SetEscapeHTML(false)
	if err := enc.Encode(v); err != nil {
		return nil, err
	}
	return bytes.TrimSuffix(buf.Bytes(), []byte("\n")), nil
}

func semanticallyEqualJSON(a, b []byte) bool {
	var va, vb any
	decA := json.NewDecoder(bytes.NewReader(a))
	decA.UseNumber()
	if err := decA.Decode(&va); err != nil {
		return false
	}
	decB := json.NewDecoder(bytes.NewReader(b))
	decB.UseNumber()
	if err := decB.Decode(&vb); err != nil {
		return false
	}
	return reflect.DeepEqual(va, vb)
}

func requireHomeDir(homeDir string) (string, error) {
	home := strings.TrimSpace(homeDir)
	if home == "" {
		return "", fmt.Errorf("cannot determine user home directory; specify --config-path")
	}
	return home, nil
}

func expandTilde(raw, homeDir, goos string) (string, error) {
	if raw == "~" {
		return requireHomeDir(homeDir)
	}
	if strings.HasPrefix(raw, "~/") {
		home, err := requireHomeDir(homeDir)
		if err != nil {
			return "", err
		}
		return joinOSPath(goos, home, raw[2:]), nil
	}
	if goos == "windows" && strings.HasPrefix(raw, `~\`) {
		home, err := requireHomeDir(homeDir)
		if err != nil {
			return "", err
		}
		return joinOSPath(goos, home, raw[2:]), nil
	}
	return raw, nil
}

func isOSPathAbs(p, goos string) bool {
	if goos == "windows" {
		if len(p) >= 3 && isASCIIAlpha(p[0]) && p[1] == ':' && (p[2] == '\\' || p[2] == '/') {
			return true
		}
		return strings.HasPrefix(p, `\\`)
	}
	return strings.HasPrefix(p, "/")
}

func isASCIIAlpha(b byte) bool {
	return (b >= 'a' && b <= 'z') || (b >= 'A' && b <= 'Z')
}

func joinOSPath(goos string, elems ...string) string {
	if goos == "windows" {
		var parts []string
		for _, e := range elems {
			e = strings.ReplaceAll(e, "/", `\`)
			e = strings.TrimRight(e, `\`)
			if len(parts) > 0 {
				e = strings.TrimLeft(e, `\`)
			}
			if e != "" {
				parts = append(parts, e)
			}
		}
		return cleanOSPath(strings.Join(parts, `\`), goos)
	}
	return cleanOSPath(path.Join(elems...), goos)
}

func cleanOSPath(p, goos string) string {
	if goos == "windows" {
		slash := strings.ReplaceAll(p, `\`, "/")
		// Preserve Windows drive letter prefix across path.Clean
		if len(slash) >= 2 && isASCIIAlpha(slash[0]) && slash[1] == ':' {
			drive := slash[:2]
			rest := slash[2:]
			cleaned := path.Clean(rest)
			if cleaned == "." {
				return drive + `\`
			}
			return drive + strings.ReplaceAll(cleaned, "/", `\`)
		}
		// Preserve Windows UNC prefix (\\server\share\...) across path.Clean
		if strings.HasPrefix(slash, "//") {
			cleaned := path.Clean(slash[1:])
			return `\` + strings.ReplaceAll(cleaned, "/", `\`)
		}
		return strings.ReplaceAll(path.Clean(slash), "/", `\`)
	}
	return path.Clean(p)
}
