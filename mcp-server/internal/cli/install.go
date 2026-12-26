package cli

import (
	"errors"
	"flag"
	"fmt"
	"io"
	"path/filepath"
)

// RunInstallPlugin executes the `vp-mcp-bridge install-plugin` subcommand and returns an exit code.
func RunInstallPlugin(args []string, env *Env) int {
	env = env.normalize()

	fs := flag.NewFlagSet("install-plugin", flag.ContinueOnError)
	fs.SetOutput(io.Discard)
	dryRun := fs.Bool("dry-run", false, "show planned installation actions without writing any files")
	vpDir := fs.String("vp-dir", "", "path to Visual Paradigm installation directory (for 18.1+ compatibility check)")
	pluginsDir := fs.String("plugins-dir", "", "override Visual Paradigm user plugins directory")
	pluginArchive := fs.String("plugin-archive", "", "path to plugin .tar.gz archive or directory containing plugin.xml and vp-mcp-bridge.jar")

	if err := fs.Parse(args); err != nil {
		if errors.Is(err, flag.ErrHelp) {
			printInstallUsage(env.Stdout)
			return 0
		}
		fmt.Fprintf(env.Stderr, "install-plugin: %v\n", err)
		printInstallUsage(env.Stderr)
		return 2
	}
	if fs.NArg() > 0 {
		fmt.Fprintf(env.Stderr, "install-plugin: unexpected positional arguments: %v\n", fs.Args())
		return 2
	}

	vpInfo, err := DetectVP(env, *vpDir)
	if err != nil {
		fmt.Fprintf(env.Stderr, "[FAIL] %v\n", err)
		return 1
	}
	if vpInfo.Detected {
		if vpInfo.VersionKnown && !vpInfo.Compatible {
			fmt.Fprintf(
				env.Stderr,
				"[FAIL] Visual Paradigm %s detected at %s, but vp-mcp-bridge requires Visual Paradigm %s or newer.\n",
				vpInfo.Version, vpInfo.Path, MinVPVersion,
			)
			return 1
		}
		if vpInfo.VersionKnown {
			fmt.Fprintf(env.Stdout, "[OK]   Visual Paradigm %s detected at %s\n", vpInfo.Version, vpInfo.Path)
		} else if vpInfo.Version != "" {
			fmt.Fprintf(env.Stdout, "[WARN] Visual Paradigm found at %s, but version %q could not be parsed (requires %s+)\n", vpInfo.Path, vpInfo.Version, MinVPVersion)
		} else {
			fmt.Fprintf(env.Stdout, "[WARN] Visual Paradigm found at %s, but version could not be determined (requires %s+)\n", vpInfo.Path, MinVPVersion)
		}
	} else {
		fmt.Fprintf(
			env.Stdout,
			"[WARN] Visual Paradigm installation could not be auto-detected (pass --vp-dir to verify %s+ compatibility); continuing installation.\n",
			MinVPVersion,
		)
	}

	bundle, err := ResolveBundle(env, *pluginArchive)
	if err != nil {
		fmt.Fprintf(env.Stderr, "[FAIL] %v\n", err)
		return 1
	}

	targetDir, err := env.ResolvePluginTargetDir(*pluginsDir)
	if err != nil {
		fmt.Fprintf(env.Stderr, "[FAIL] %v\n", err)
		return 1
	}

	bundleKind := "directory"
	if bundle.IsArchive {
		bundleKind = "archive"
	}

	if *dryRun {
		fmt.Fprintf(env.Stdout, "[DRY]  Plugin bundle (%s): %s\n", bundleKind, bundle.Path)
		fmt.Fprintf(env.Stdout, "[DRY]  Target plugin directory: %s\n", targetDir)
		fmt.Fprintf(env.Stdout, "[DRY]  Planned atomic actions:\n")
		fmt.Fprintf(env.Stdout, "         - atomically write %s (temp file + sync + rename)\n", filepath.Join(targetDir, PluginJARFile))
		fmt.Fprintf(env.Stdout, "         - atomically write %s (temp file + sync + rename)\n", filepath.Join(targetDir, PluginXMLFile))
		fmt.Fprintf(env.Stdout, "No files were modified (--dry-run).\n")
		fmt.Fprintf(env.Stdout, "Reminder: restart Visual Paradigm after installing if it is currently running.\n")
		return 0
	}

	xmlInfo, err := InstallBundleFiles(bundle, targetDir)
	if err != nil {
		fmt.Fprintf(env.Stderr, "[FAIL] %v\n", err)
		return 1
	}

	fmt.Fprintf(env.Stdout, "[OK]   Installed VP MCP Bridge plugin %s from %s (%s)\n", xmlInfo.Version, bundle.Path, bundleKind)
	fmt.Fprintf(env.Stdout, "         - %s\n", filepath.Join(targetDir, PluginXMLFile))
	fmt.Fprintf(env.Stdout, "         - %s\n", filepath.Join(targetDir, PluginJARFile))
	fmt.Fprintf(env.Stdout, "\nNext steps:\n")
	fmt.Fprintf(env.Stdout, "  1. Restart Visual Paradigm if it is currently running so it loads the updated plugin.\n")
	fmt.Fprintf(env.Stdout, "  2. Run `vp-mcp-bridge doctor` to verify the bridge and print your MCP client config.\n")
	return 0
}

func printInstallUsage(w io.Writer) {
	fmt.Fprintln(w, "Usage: vp-mcp-bridge install-plugin [flags]")
	fmt.Fprintln(w, "")
	fmt.Fprintln(w, "Install or upgrade the Visual Paradigm plugin atomically (temp file + sync + rename).")
	fmt.Fprintln(w, "")
	fmt.Fprintln(w, "Flags:")
	fmt.Fprintln(w, "  --dry-run                Print resolved bundle, target directory, and planned actions without writing")
	fmt.Fprintln(w, "  --vp-dir <path>          Visual Paradigm installation directory for 18.1+ version verification")
	fmt.Fprintln(w, "  --plugins-dir <path>     Override Visual Paradigm user plugins directory")
	fmt.Fprintln(w, "  --plugin-archive <path>  Path to plugin .tar.gz archive or unpacked plugin directory")
}
