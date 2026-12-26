package cli

import (
	"errors"
	"flag"
	"fmt"
	"io"
	"strings"

	"github.com/venth/vp-mcp-bridge/mcp-server/internal/clientconfig"
	"github.com/venth/vp-mcp-bridge/mcp-server/internal/vpclient"
)

// RunConfigureClient executes `vp-mcp-bridge configure-client` and returns an exit code.
//
// Exit code semantics:
//   - 0: Success (or -h / --help).
//   - 1: Operational error (executable/home resolution, malformed existing JSON, I/O error).
//   - 2: Invalid CLI arguments (missing/unknown --client, invalid --bridge-url, unknown flags).
func RunConfigureClient(args []string, env *Env) int {
	env = env.normalize()

	fs := flag.NewFlagSet("configure-client", flag.ContinueOnError)
	fs.SetOutput(io.Discard)
	clientName := fs.String("client", "", "target MCP client (antigravity, claude-desktop, claude-code, cursor)")
	configPathFlag := fs.String("config-path", "", "override the default client config file path")
	dryRun := fs.Bool("dry-run", false, "print planned status and JSON without modifying files")
	readOnly := fs.Bool("read-only", false, "configure server with --read-only to disable write tools")
	bridgeURL := fs.String("bridge-url", vpclient.DefaultBaseURL, "Visual Paradigm loopback bridge URL")

	if err := fs.Parse(args); err != nil {
		if errors.Is(err, flag.ErrHelp) {
			printConfigureClientUsage(env.Stdout)
			return 0
		}
		fmt.Fprintf(env.Stderr, "configure-client: %v\n", err)
		printConfigureClientUsage(env.Stderr)
		return 2
	}
	if fs.NArg() > 0 {
		fmt.Fprintf(env.Stderr, "configure-client: unexpected positional arguments: %v\n", fs.Args())
		printConfigureClientUsage(env.Stderr)
		return 2
	}

	selectedClient := strings.TrimSpace(*clientName)
	if selectedClient == "" {
		fmt.Fprintln(env.Stderr, "configure-client: --client is required")
		printConfigureClientUsage(env.Stderr)
		return 2
	}
	if !clientconfig.IsSupportedClient(selectedClient) {
		fmt.Fprintf(
			env.Stderr,
			"configure-client: unsupported client %q (expected one of: %s)\n",
			selectedClient, strings.Join(clientconfig.SupportedClients, ", "),
		)
		printConfigureClientUsage(env.Stderr)
		return 2
	}

	normalizedURL, err := clientconfig.ValidateBridgeURL(*bridgeURL)
	if err != nil {
		fmt.Fprintf(env.Stderr, "configure-client: %v\n", err)
		printConfigureClientUsage(env.Stderr)
		return 2
	}

	execPath, err := clientconfig.ResolveExecutablePath(env.Executable)
	if err != nil {
		fmt.Fprintf(env.Stderr, "[FAIL] %v\n", err)
		return 1
	}

	entry, err := clientconfig.BuildServerEntry(execPath, normalizedURL, *readOnly)
	if err != nil {
		fmt.Fprintf(env.Stderr, "[FAIL] %v\n", err)
		return 1
	}

	homeDir, homeErr := env.UserHomeDir()
	if homeErr != nil {
		homeDir = ""
	}
	targetPath, err := clientconfig.ResolveConfigPath(selectedClient, *configPathFlag, clientconfig.PathEnv{
		GOOS:            env.GOOS,
		HomeDir:         homeDir,
		AppData:         env.Getenv("APPDATA"),
		ClaudeConfigDir: env.Getenv("CLAUDE_CONFIG_DIR"),
	})
	if err != nil {
		fmt.Fprintf(env.Stderr, "[FAIL] %v\n", err)
		return 1
	}

	res, err := clientconfig.Apply(clientconfig.ApplyOptions{
		Client:     selectedClient,
		ConfigPath: targetPath,
		Entry:      entry,
		DryRun:     *dryRun,
	})
	if err != nil {
		fmt.Fprintf(env.Stderr, "[FAIL] %v\n", err)
		return 1
	}

	if *dryRun {
		fmt.Fprintf(env.Stdout, "[DRY]  Client: %s\n", res.Client)
		fmt.Fprintf(env.Stdout, "[DRY]  Config path: %s\n", res.ConfigPath)
		fmt.Fprintf(env.Stdout, "[DRY]  Binary path: %s\n", res.Entry.Command)
		fmt.Fprintf(env.Stdout, "[DRY]  Planned status: %s\n", res.Status)
		fmt.Fprintln(env.Stdout, "No files were modified (--dry-run).")
		fmt.Fprint(env.Stdout, string(res.JSON))
		return 0
	}

	fmt.Fprintf(env.Stdout, "[OK]   Client: %s\n", res.Client)
	fmt.Fprintf(env.Stdout, "[OK]   Config path: %s\n", res.ConfigPath)
	fmt.Fprintf(env.Stdout, "[OK]   Binary path: %s\n", res.Entry.Command)
	fmt.Fprintf(env.Stdout, "[OK]   Status: %s\n", res.Status)
	fmt.Fprintf(env.Stdout, "Reminder: restart or reload %s to pick up the MCP server configuration.\n", res.Client)
	return 0
}

func printConfigureClientUsage(w io.Writer) {
	fmt.Fprintln(w, "Usage: vp-mcp-bridge configure-client --client <name> [flags]")
	fmt.Fprintln(w, "")
	fmt.Fprintln(w, "Safely merge the vp-mcp-bridge MCP server entry into a client configuration file.")
	fmt.Fprintln(w, "")
	fmt.Fprintln(w, "Flags:")
	fmt.Fprintf(w, "  --client <name>       Target MCP client (%s) [required]\n", strings.Join(clientconfig.SupportedClients, ", "))
	fmt.Fprintln(w, "  --config-path <path>  Override default client config path (supports ~/ and relative paths)")
	fmt.Fprintln(w, "  --dry-run             Show planned status and JSON without modifying files")
	fmt.Fprintln(w, "  --read-only           Add \"args\": [\"--read-only\"] to disable write tools")
	fmt.Fprintf(w, "  --bridge-url <url>    Loopback bridge URL written to env.VP_BRIDGE_URL (default: %s)\n", vpclient.DefaultBaseURL)
}
