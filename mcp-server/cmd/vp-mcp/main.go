package main

import (
	"context"
	"errors"
	"flag"
	"io"
	"log/slog"
	"os"
	"os/signal"
	"strings"
	"syscall"

	"github.com/modelcontextprotocol/go-sdk/mcp"

	"github.com/venth/vp-mcp-bridge/mcp-server/internal/mcpserver"
	"github.com/venth/vp-mcp-bridge/mcp-server/internal/vpclient"
)

const (
	version     = "0.2.0"
	envReadOnly = "VP_MCP_READ_ONLY"
)

type config struct {
	ReadOnly bool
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
	fs := flag.NewFlagSet("vp-mcp", flag.ContinueOnError)
	fs.SetOutput(io.Discard)
	readOnly := fs.Bool("read-only", defaultReadOnly, "disable all write tools and expose only read-only MCP tools")
	if err := fs.Parse(args); err != nil {
		return config{}, err
	}
	return config{ReadOnly: *readOnly}, nil
}

func main() {
	logger := slog.New(slog.NewTextHandler(os.Stderr, &slog.HandlerOptions{
		Level: slog.LevelInfo,
	}))

	cfg, err := parseConfig(os.Args[1:], os.Getenv)
	if err != nil {
		logger.Error("invalid command-line arguments", "error", err)
		os.Exit(2)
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

	logger.Info("starting vp-mcp server", "version", version, "bridge_url", baseURL, "read_only", cfg.ReadOnly)

	if err := server.Run(ctx, &mcp.StdioTransport{}); err != nil && !errors.Is(err, context.Canceled) {
		logger.Error("vp-mcp server terminated with error", "error", err)
		os.Exit(1)
	}

	logger.Info("vp-mcp server stopped")
}
