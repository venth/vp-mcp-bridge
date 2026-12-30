package main

import (
	"context"
	"errors"
	"flag"
	"fmt"
	"io"
	"log/slog"
	"os"
	"os/signal"
	"strings"
	"syscall"

	"github.com/modelcontextprotocol/go-sdk/mcp"

	"github.com/venth/vp-mcp-bridge/mcp-server/internal/cli"
	"github.com/venth/vp-mcp-bridge/mcp-server/internal/mcpserver"
	"github.com/venth/vp-mcp-bridge/mcp-server/internal/vpclient"
)

const envReadOnly = "VP_MCP_READ_ONLY"

var version = "0.4.2"

type config struct {
	ReadOnly    bool
	ShowVersion bool
	ShowHelp    bool
}

func parseReadOnlyEnv(val string) bool {
	switch strings.ToLower(strings.TrimSpace(val)) {
	case "true", "1":
		return true
	default:
		return false
	}
}

func parseConfig(args []string, getenv func(string) string) (config, error) {
	defaultReadOnly := parseReadOnlyEnv(getenv(envReadOnly))
	fs := flag.NewFlagSet("vp-mcp-bridge", flag.ContinueOnError)
	fs.SetOutput(io.Discard)
	readOnly := fs.Bool("read-only", defaultReadOnly, "disable all write tools and expose only read-only MCP tools")
	showVersion := fs.Bool("version", false, "print version and exit")
	showVersionShort := fs.Bool("v", false, "print version and exit")
	if err := fs.Parse(args); err != nil {
		if errors.Is(err, flag.ErrHelp) {
			return config{ShowHelp: true}, nil
		}
		return config{}, err
	}
	if fs.NArg() > 0 {
		return config{}, fmt.Errorf("unexpected arguments: %v", fs.Args())
	}
	return config{
		ReadOnly:    *readOnly,
		ShowVersion: *showVersion || *showVersionShort,
	}, nil
}

func printUsage(w io.Writer) {
	fmt.Fprintln(w, "Usage:")
	fmt.Fprintln(w, "  vp-mcp-bridge [--read-only]       Start stdio MCP server (default)")
	fmt.Fprintln(w, "  vp-mcp-bridge install-plugin      Install or upgrade the Visual Paradigm plugin atomically")
	fmt.Fprintln(w, "  vp-mcp-bridge configure-client    Configure an MCP client (antigravity, claude-desktop, claude-code, cursor)")
	fmt.Fprintln(w, "  vp-mcp-bridge doctor              Verify Visual Paradigm, plugin, and loopback bridge health")
	fmt.Fprintln(w, "  vp-mcp-bridge snapshot            Export a canonical semantic snapshot from Visual Paradigm")
	fmt.Fprintln(w, "  vp-mcp-bridge diff                Compare two canonical snapshots (or a snapshot against --live)")
	fmt.Fprintln(w, "  vp-mcp-bridge version             Print CLI version")
	fmt.Fprintln(w, "")
	fmt.Fprintln(w, "Flags (stdio MCP server mode):")
	fmt.Fprintln(w, "  --read-only       Disable all write tools (or set VP_MCP_READ_ONLY=true)")
	fmt.Fprintln(w, "  --version, -v     Print CLI version and exit")
	fmt.Fprintln(w, "  -h, --help        Show this help message")
}

// dispatchSubcommand handles CLI subcommands when args[0] does not start with "-".
// Returns (handled, exitCode).
func dispatchSubcommand(args []string, env *cli.Env) (bool, int) {
	if len(args) == 0 || strings.HasPrefix(args[0], "-") {
		return false, 0
	}

	switch args[0] {
	case "version":
		if len(args) > 1 {
			fmt.Fprintf(env.Stderr, "version: unexpected arguments: %v\n", args[1:])
			return true, 2
		}
		fmt.Fprintf(env.Stdout, "vp-mcp-bridge %s\n", version)
		return true, 0
	case "install-plugin":
		return true, cli.RunInstallPlugin(args[1:], env)
	case "configure-client":
		return true, cli.RunConfigureClient(args[1:], env)
	case "doctor":
		return true, cli.RunDoctor(args[1:], env, version)
	case "snapshot":
		return true, cli.RunSnapshot(args[1:], env)
	case "diff":
		return true, cli.RunDiff(args[1:], env)
	case "help":
		printUsage(env.Stdout)
		return true, 0
	default:
		fmt.Fprintf(env.Stderr, "vp-mcp-bridge: unknown subcommand %q\n\n", args[0])
		printUsage(env.Stderr)
		return true, 2
	}
}

func main() {
	env := cli.DefaultEnv()
	if handled, code := dispatchSubcommand(os.Args[1:], env); handled {
		os.Exit(code)
	}

	logger := slog.New(slog.NewTextHandler(os.Stderr, &slog.HandlerOptions{
		Level: slog.LevelInfo,
	}))

	cfg, err := parseConfig(os.Args[1:], os.Getenv)
	if err != nil {
		logger.Error("invalid command-line arguments", "error", err)
		os.Exit(2)
	}
	if cfg.ShowHelp {
		printUsage(os.Stdout)
		return
	}
	if cfg.ShowVersion {
		fmt.Fprintf(os.Stdout, "vp-mcp-bridge %s\n", version)
		return
	}

	baseURL := vpclient.BaseURLFromEnv()
	client, err := vpclient.NewClient(baseURL, nil)
	if err != nil {
		logger.Error("invalid Visual Paradigm bridge configuration", "url", baseURL, "error", err)
		os.Exit(1)
	}

	server := mcpserver.New(client, version, mcpserver.Options{ReadOnly: cfg.ReadOnly})

	ctx, stop := signal.NotifyContext(context.Background(), syscall.SIGINT, syscall.SIGTERM)
	defer stop()

	logger.Info("starting vp-mcp-bridge server", "version", version, "bridge_url", baseURL, "read_only", cfg.ReadOnly)

	if err := server.Run(ctx, &mcp.StdioTransport{}); err != nil && !errors.Is(err, context.Canceled) {
		logger.Error("vp-mcp-bridge server terminated with error", "error", err)
		os.Exit(1)
	}

	logger.Info("vp-mcp-bridge server stopped")
}
