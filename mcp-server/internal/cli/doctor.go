package cli

import (
	"context"
	"errors"
	"flag"
	"fmt"
	"io"
	"os"
	"path/filepath"
	"strings"
	"time"

	"github.com/venth/vp-mcp-bridge/mcp-server/internal/clientconfig"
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
	case !vpInfo.VersionKnown:
		if vpInfo.Version != "" {
			fmt.Fprintf(env.Stdout, "[WARN] Visual Paradigm installation: found at %s, version %q could not be parsed (requires %s+)\n", vpInfo.Path, vpInfo.Version, MinVPVersion)
		} else {
			fmt.Fprintf(env.Stdout, "[WARN] Visual Paradigm installation: found at %s, version unknown (requires %s+)\n", vpInfo.Path, MinVPVersion)
		}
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

			// Explicit stale-running-plugin check:
			// When runningVer is empty (pre-0.4.0 bridge), only instruct the user to restart VP
			// if on-disk plugin.xml is already >= 0.4.0. When on-disk is also < 0.4.0 (e.g. 0.3.0),
			// the CLI-vs-disk mismatch warning above already directs them to run install-plugin.
			staleRunning := false
			if onDiskVersion != "" {
				if runningVer == "" {
					staleRunning = isVersionAtLeast(onDiskVersion, parsedVersion{major: 0, minor: 4, patch: 0})
				} else if runningVer != onDiskVersion {
					staleRunning = true
				}
			}
			if staleRunning {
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

			caps := health.Capabilities
			if caps == nil && projErr == nil && proj != nil {
				caps = proj.Capabilities
			}
			if caps != nil {
				tier := strings.TrimSpace(caps.EditionTier)
				if tier == "" {
					tier = "unknown"
				}
				fmt.Fprintf(
					env.Stdout,
					"[OK]   Capabilities: edition_tier=%s, diagram_types=[%s], export_formats=[%s]\n",
					tier,
					strings.Join(caps.DiagramTypes, ", "),
					strings.Join(caps.ExportFormats, ", "),
				)
			}
		}
	}

	// 5. Always print ready-to-paste MCP client JSON configuration snippet
	commandPath, cmdErr := clientconfig.ResolveExecutablePath(env.Executable)
	if cmdErr != nil {
		commandPath = clientconfig.ServerName
	}
	fmt.Fprintln(env.Stdout, "")
	fmt.Fprintln(env.Stdout, "MCP client configuration snippet (add \"args\": [\"--read-only\"] to disable write tools):")
	fmt.Fprintln(env.Stdout, MCPClientConfigJSONForCommand(commandPath, bridgeURL))
	fmt.Fprintln(env.Stdout, "")
	fmt.Fprintln(env.Stdout, "To configure a client automatically, run:")
	fmt.Fprintf(env.Stdout, "  vp-mcp-bridge configure-client --client <%s>\n", strings.Join(clientconfig.SupportedClients, "|"))

	if hardFailure {
		return 1
	}
	return 0
}

// MCPClientConfigJSON returns a valid, ready-to-paste JSON snippet configuring vp-mcp-bridge
// using the default command name "vp-mcp-bridge".
func MCPClientConfigJSON(bridgeURL string) string {
	return MCPClientConfigJSONForCommand(clientconfig.ServerName, bridgeURL)
}

// MCPClientConfigJSONForCommand returns the formatted MCP client JSON snippet using the
// shared clientconfig builder so doctor output matches configure-client output.
func MCPClientConfigJSONForCommand(commandPath, bridgeURL string) string {
	targetURL := strings.TrimSpace(bridgeURL)
	if _, err := clientconfig.ValidateBridgeURL(targetURL); err != nil {
		targetURL = vpclient.DefaultBaseURL
	}
	entry, err := clientconfig.BuildServerEntry(commandPath, targetURL, false)
	if err != nil {
		entry, _ = clientconfig.BuildServerEntry(clientconfig.ServerName, vpclient.DefaultBaseURL, false)
	}
	b, err := clientconfig.FormatSnippet(entry)
	if err != nil {
		return ""
	}
	return strings.TrimSuffix(string(b), "\n")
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
