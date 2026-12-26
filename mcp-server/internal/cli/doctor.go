package cli

import (
	"context"
	"encoding/json"
	"errors"
	"flag"
	"fmt"
	"io"
	"os"
	"path/filepath"
	"strings"
	"time"

	"github.com/venth/vp-mcp-bridge/mcp-server/internal/vpclient"
)

// RunDoctor executes `vp-mcp-bridge doctor` diagnostics and returns an exit code.
//
// Exit code semantics:
//   - 0: All checks passed or only non-fatal warnings occurred (e.g., Visual Paradigm is currently offline,
//     Visual Paradigm install dir could not be auto-detected, or a running VP instance still holds an older plugin).
//   - 1: Hard failure (e.g., Visual Paradigm < 18.1, invalid explicit --vp-dir, or installed plugin files missing/corrupt).
//   - 2: Invalid CLI arguments.
func RunDoctor(args []string, env *Env, cliVersion string) int {
	env = env.normalize()

	fs := flag.NewFlagSet("doctor", flag.ContinueOnError)
	fs.SetOutput(io.Discard)
	vpDir := fs.String("vp-dir", "", "path to Visual Paradigm installation directory")
	pluginsDir := fs.String("plugins-dir", "", "override Visual Paradigm user plugins directory")
	bridgeURLFlag := fs.String("bridge-url", "", "override loopback bridge URL (defaults to VP_BRIDGE_URL or http://127.0.0.1:19876)")

	if err := fs.Parse(args); err != nil {
		if errors.Is(err, flag.ErrHelp) {
			printDoctorUsage(env.Stdout)
			return 0
		}
		fmt.Fprintf(env.Stderr, "doctor: %v\n", err)
		printDoctorUsage(env.Stderr)
		return 2
	}
	if fs.NArg() > 0 {
		fmt.Fprintf(env.Stderr, "doctor: unexpected positional arguments: %v\n", fs.Args())
		return 2
	}

	hardFailure := false

	// 1. CLI version
	fmt.Fprintf(env.Stdout, "[OK]   CLI version: vp-mcp-bridge %s\n", cliVersion)

	// 2. Visual Paradigm installation & 18.1+ compatibility
	vpInfo, vpErr := DetectVP(env, *vpDir)
	switch {
	case vpErr != nil:
		hardFailure = true
		fmt.Fprintf(env.Stdout, "[FAIL] Visual Paradigm installation: %v\n", vpErr)
	case !vpInfo.Detected:
		fmt.Fprintf(env.Stdout, "[WARN] Visual Paradigm installation: not auto-detected (pass --vp-dir to verify %s+ compatibility)\n", MinVPVersion)
	case vpInfo.Version == "":
		fmt.Fprintf(env.Stdout, "[WARN] Visual Paradigm installation: found at %s, version unknown (requires %s+)\n", vpInfo.Path, MinVPVersion)
	case !vpInfo.Compatible:
		hardFailure = true
		fmt.Fprintf(env.Stdout, "[FAIL] Visual Paradigm installation: version %s at %s is below minimum %s\n", vpInfo.Version, vpInfo.Path, MinVPVersion)
	default:
		fmt.Fprintf(env.Stdout, "[OK]   Visual Paradigm installation: version %s (%s)\n", vpInfo.Version, vpInfo.Path)
	}

	// 3. Installed plugin files
	var onDiskVersion string
	targetDir, dirErr := env.ResolvePluginTargetDir(*pluginsDir)
	if dirErr != nil {
		hardFailure = true
		fmt.Fprintf(env.Stdout, "[FAIL] Installed plugin directory: %v\n", dirErr)
	} else {
		xmlPath := filepath.Join(targetDir, PluginXMLFile)
		jarPath := filepath.Join(targetDir, PluginJARFile)

		xmlInfo, xmlErr := ReadPluginXMLFile(xmlPath)
		jarStat, jarErr := os.Stat(jarPath)

		if xmlErr != nil || jarErr != nil || !jarStat.Mode().IsRegular() || jarStat.Size() == 0 {
			hardFailure = true
			fmt.Fprintf(env.Stdout, "[FAIL] Installed plugin files in %s:\n", targetDir)
			if xmlErr != nil {
				fmt.Fprintf(env.Stdout, "         - %s: %v\n", PluginXMLFile, xmlErr)
			}
			if jarErr != nil {
				fmt.Fprintf(env.Stdout, "         - %s: %v\n", PluginJARFile, jarErr)
			} else if !jarStat.Mode().IsRegular() || jarStat.Size() == 0 {
				fmt.Fprintf(env.Stdout, "         - %s: not a non-empty regular file\n", PluginJARFile)
			}
			fmt.Fprintf(env.Stdout, "         Run `vp-mcp-bridge install-plugin` to install the plugin.\n")
		} else {
			onDiskVersion = xmlInfo.Version
			fmt.Fprintf(
				env.Stdout,
				"[OK]   Installed plugin files: version %s (%s, %s %d bytes)\n",
				onDiskVersion, targetDir, PluginJARFile, jarStat.Size(),
			)
			if cliVersion != "" && onDiskVersion != cliVersion {
				fmt.Fprintf(
					env.Stdout,
					"[WARN] Plugin version on disk (%s) differs from CLI version (%s); run `vp-mcp-bridge install-plugin` to align versions.\n",
					onDiskVersion, cliVersion,
				)
			}
		}
	}

	// 4. Loopback bridge health (GET /health + GET /project)
	bridgeURL := strings.TrimSpace(*bridgeURLFlag)
	if bridgeURL == "" {
		bridgeURL = strings.TrimSpace(env.Getenv(vpclient.EnvBridgeURL))
	}
	if bridgeURL == "" {
		bridgeURL = vpclient.DefaultBaseURL
	}

	client, clientErr := env.NewBridgeClient(bridgeURL)
	if clientErr != nil {
		hardFailure = true
		fmt.Fprintf(env.Stdout, "[FAIL] Bridge URL: %v\n", clientErr)
	} else {
		ctx, cancel := context.WithTimeout(context.Background(), 3*time.Second)
		health, healthErr := client.Health(ctx)
		cancel()

		if healthErr != nil {
			fmt.Fprintf(env.Stdout, "[WARN] Loopback bridge offline at %s (%v)\n", bridgeURL, healthErr)
			fmt.Fprintf(env.Stdout, "         Start or restart Visual Paradigm Desktop, then re-run `vp-mcp-bridge doctor`.\n")
		} else {
			runningVer := strings.TrimSpace(health.PluginVersion)
			vpVerSuffix := ""
			if strings.TrimSpace(health.VpVersion) != "" {
				vpVerSuffix = fmt.Sprintf(", vpVersion=%s", health.VpVersion)
			}
			runningVerLabel := runningVer
			if runningVerLabel == "" {
				runningVerLabel = "unknown (pre-0.4.0)"
			}
			fmt.Fprintf(
				env.Stdout,
				"[OK]   Loopback bridge reachable at %s (status=%s, pluginVersion=%s%s)\n",
				bridgeURL, health.Status, runningVerLabel, vpVerSuffix,
			)

			// Explicit stale-running-plugin check
			if onDiskVersion != "" && runningVer != onDiskVersion {
				fmt.Fprintf(
					env.Stdout,
					"[WARN] Stale running plugin detected: on-disk plugin.xml is %s, but running bridge reports %s — restart Visual Paradigm to load the installed version.\n",
					onDiskVersion, runningVerLabel,
				)
			}

			// Query GET /project for vp_edition and loaded project summary
			pCtx, pCancel := context.WithTimeout(context.Background(), 3*time.Second)
			proj, projErr := client.GetProjectInfo(pCtx)
			pCancel()
			if projErr != nil {
				if health.ProjectLoaded {
					fmt.Fprintf(env.Stdout, "[WARN] Project info unavailable via GET /project (%v); /health reports project %q\n", projErr, health.ProjectName)
				} else {
					fmt.Fprintf(env.Stdout, "[OK]   Project status: no project currently open\n")
				}
			} else {
				edition := strings.TrimSpace(proj.VpEdition)
				if edition == "" {
					edition = "unknown"
				}
				if health.ProjectLoaded || strings.TrimSpace(proj.ProjectName) != "" {
					fmt.Fprintf(
						env.Stdout,
						"[OK]   Project status: %q (vp_edition=%s, diagrams=%d, elements=%d)\n",
						proj.ProjectName, edition, proj.DiagramCount, proj.ModelElementCount,
					)
				} else {
					fmt.Fprintf(
						env.Stdout,
						"[OK]   Project status: no project open (vp_edition=%s)\n",
						edition,
					)
				}
			}
		}
	}

	// 5. Always print ready-to-paste MCP client JSON configuration snippet
	fmt.Fprintln(env.Stdout, "")
	fmt.Fprintln(env.Stdout, "MCP client configuration snippet (add \"args\": [\"--read-only\"] to disable write tools):")
	fmt.Fprintln(env.Stdout, MCPClientConfigJSON())

	if hardFailure {
		return 1
	}
	return 0
}

// MCPClientConfigJSON returns a valid, ready-to-paste JSON snippet configuring vp-mcp-bridge.
func MCPClientConfigJSON() string {
	snippet := map[string]any{
		"mcpServers": map[string]any{
			"vp-mcp-bridge": map[string]any{
				"command": "vp-mcp-bridge",
			},
		},
	}
	b, _ := json.MarshalIndent(snippet, "", "  ")
	return string(b)
}

func printDoctorUsage(w io.Writer) {
	fmt.Fprintln(w, "Usage: vp-mcp-bridge doctor [flags]")
	fmt.Fprintln(w, "")
	fmt.Fprintln(w, "Verify Visual Paradigm 18.1+ installation, installed plugin files, and loopback bridge health.")
	fmt.Fprintln(w, "Exits 0 when healthy or only warnings occur (e.g., VP offline); exits 1 on hard failures.")
	fmt.Fprintln(w, "")
	fmt.Fprintln(w, "Flags:")
	fmt.Fprintln(w, "  --vp-dir <path>       Visual Paradigm installation directory")
	fmt.Fprintln(w, "  --plugins-dir <path>  Override Visual Paradigm user plugins directory")
	fmt.Fprintln(w, "  --bridge-url <url>    Override loopback bridge URL (default: VP_BRIDGE_URL or http://127.0.0.1:19876)")
}
