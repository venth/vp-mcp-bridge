//go:build e2e

package e2e_test

import (
	"bytes"
	"context"
	"crypto/rand"
	"encoding/hex"
	"encoding/json"
	"errors"
	"fmt"
	"io"
	"net"
	"net/http"
	"os"
	"os/exec"
	"path/filepath"
	"runtime"
	"strings"
	"sync"
	"testing"
	"time"

	"github.com/modelcontextprotocol/go-sdk/mcp"

	"github.com/venth/vp-mcp-bridge/mcp-server/e2e"
	"github.com/venth/vp-mcp-bridge/mcp-server/internal/vpclient"
)

const (
	defaultLiveBaseURL   = "http://127.0.0.1:19876"
	vpPluginID           = "io.github.venth.vpmcp"
	shutdownTokenHeader  = "X-VP-Bridge-Shutdown-Token"
	headlessStartTimeout = 90 * time.Second
	headlessStopTimeout  = 15 * time.Second
	healthCheckTimeout   = 3 * time.Second
	mcpCallTimeout       = 30 * time.Second
)

type lockedBuffer struct {
	mu  sync.Mutex
	buf bytes.Buffer
}

func (b *lockedBuffer) Write(p []byte) (int, error) {
	b.mu.Lock()
	defer b.mu.Unlock()
	return b.buf.Write(p)
}

func (b *lockedBuffer) String() string {
	b.mu.Lock()
	defer b.mu.Unlock()
	return b.buf.String()
}

type e2eEnv struct {
	mode          string
	baseURL       string
	binPath       string
	skipIfOffline bool
	offlineReason string

	headlessCmd   *exec.Cmd
	headlessLog   *lockedBuffer
	headlessDone  chan error
	shutdownToken string
	tempDir       string
}

var testEnv *e2eEnv

func TestMain(m *testing.M) {
	env, cleanup, err := setupE2EEnv()
	if err != nil {
		fmt.Fprintf(os.Stderr, "e2e setup failed: %v\n", err)
		os.Exit(1)
	}
	testEnv = env

	code := m.Run()
	cleanup()
	if env.mode == "headless" && (code != 0 || isTruthy(os.Getenv("VP_E2E_VERBOSE"))) {
		env.dumpHeadlessLog()
	}
	os.Exit(code)
}

func setupE2EEnv() (*e2eEnv, func(), error) {
	mode := strings.ToLower(strings.TrimSpace(os.Getenv("VP_E2E_MODE")))
	if mode == "" {
		mode = "live"
	}

	tempDir, err := os.MkdirTemp("", "vp-mcp-e2e-*")
	if err != nil {
		return nil, func() {}, fmt.Errorf("create temp dir: %w", err)
	}

	env := &e2eEnv{
		mode:          mode,
		skipIfOffline: isTruthy(os.Getenv("VP_E2E_SKIP_IF_OFFLINE")),
		tempDir:       tempDir,
	}

	cleanup := func() {
		env.stopHeadless()
		_ = os.RemoveAll(tempDir)
	}

	binPath, err := resolveOrBuildBinary(tempDir)
	if err != nil {
		cleanup()
		return nil, func() {}, err
	}
	env.binPath = binPath

	switch mode {
	case "live":
		baseURL := strings.TrimRight(strings.TrimSpace(os.Getenv("VP_E2E_BASE_URL")), "/")
		if baseURL == "" {
			baseURL = defaultLiveBaseURL
		}
		env.baseURL = baseURL
		if err := checkLiveBridgeHealth(baseURL); err != nil {
			env.offlineReason = fmt.Sprintf(
				"Visual Paradigm bridge is not reachable at %s/health (%v). "+
					"Start Visual Paradigm Desktop with the vp-mcp-bridge plugin installed and open a project, "+
					"then verify with: curl -sS %s/health "+
					"(or set VP_E2E_SKIP_IF_OFFLINE=1 to skip when offline).",
				baseURL, err, baseURL,
			)
		}
	case "headless":
		if err := env.startHeadless(); err != nil {
			cleanup()
			return nil, func() {}, err
		}
	default:
		cleanup()
		return nil, func() {}, fmt.Errorf("unsupported VP_E2E_MODE %q (expected \"live\" or \"headless\")", mode)
	}

	return env, cleanup, nil
}

func resolveOrBuildBinary(tempDir string) (string, error) {
	if explicit := strings.TrimSpace(os.Getenv("VP_E2E_BIN")); explicit != "" {
		abs, err := filepath.Abs(explicit)
		if err != nil {
			return "", fmt.Errorf("resolve VP_E2E_BIN %q: %w", explicit, err)
		}
		info, err := os.Stat(abs)
		if err != nil {
			return "", fmt.Errorf("VP_E2E_BIN does not exist (%s): %w", abs, err)
		}
		if info.IsDir() {
			return "", fmt.Errorf("VP_E2E_BIN points to a directory: %s", abs)
		}
		return abs, nil
	}

	binName := "vp-mcp-bridge"
	if runtime.GOOS == "windows" {
		binName += ".exe"
	}
	outPath := filepath.Join(tempDir, binName)

	// go test runs with CWD set to the package directory (mcp-server/e2e).
	moduleRoot, err := filepath.Abs("..")
	if err != nil {
		return "", fmt.Errorf("resolve module root: %w", err)
	}

	cmd := exec.Command("go", "build", "-o", outPath, "./cmd/vp-mcp-bridge")
	cmd.Dir = moduleRoot
	output, err := cmd.CombinedOutput()
	if err != nil {
		return "", fmt.Errorf("build vp-mcp-bridge binary: %w\n%s", err, strings.TrimSpace(string(output)))
	}
	return outPath, nil
}

func checkLiveBridgeHealth(baseURL string) error {
	httpClient := &http.Client{Timeout: healthCheckTimeout}
	resp, err := httpClient.Get(baseURL + "/health")
	if err != nil {
		return err
	}
	defer resp.Body.Close()

	if resp.StatusCode != http.StatusOK {
		body, _ := io.ReadAll(io.LimitReader(resp.Body, 4096))
		return fmt.Errorf("HTTP %d: %s", resp.StatusCode, strings.TrimSpace(string(body)))
	}
	return nil
}

func (e *e2eEnv) startHeadless() error {
	projectSrc := strings.TrimSpace(os.Getenv("VP_E2E_PROJECT"))
	if projectSrc == "" {
		return errors.New("VP_E2E_PROJECT is required when VP_E2E_MODE=headless")
	}
	projectInfo, err := os.Stat(projectSrc)
	if err != nil {
		return fmt.Errorf("VP_E2E_PROJECT %q is not accessible: %w", projectSrc, err)
	}
	if projectInfo.IsDir() {
		return fmt.Errorf("VP_E2E_PROJECT %q must be a .vpp file, not a directory", projectSrc)
	}

	// Copy the .vpp project to a temp directory so user files are never modified.
	projectCopy := filepath.Join(e.tempDir, filepath.Base(projectSrc))
	if err := copyFile(projectSrc, projectCopy); err != nil {
		return fmt.Errorf("copy project to temp workspace: %w", err)
	}

	vpLayout, err := e2e.ResolveVPLayoutFromEnv()
	if err != nil {
		return err
	}

	// go test runs with CWD set to the package directory (mcp-server/e2e).
	repoRoot, err := filepath.Abs(filepath.Join("..", ".."))
	if err != nil {
		return fmt.Errorf("resolve repository root: %w", err)
	}
	isolatedHome, err := e2e.StageIsolatedVPHome(e2e.IsolatedVPHomeOptions{
		TempHome: filepath.Join(e.tempDir, "vp-user-home"),
		RepoRoot: repoRoot,
	})
	if err != nil {
		return fmt.Errorf("stage isolated VP user.home: %w", err)
	}

	port, err := allocateLoopbackPort()
	if err != nil {
		return fmt.Errorf("allocate ephemeral loopback port: %w", err)
	}
	token, err := randomHexToken(24)
	if err != nil {
		return fmt.Errorf("generate shutdown token: %w", err)
	}

	e.baseURL = fmt.Sprintf("http://127.0.0.1:%d", port)
	e.shutdownToken = token
	e.headlessLog = &lockedBuffer{}

	classpath := buildVPClasspath()
	pluginArgs := fmt.Sprintf("--port=%d --shutdown-token=%s", port, token)

	cmd := exec.Command(
		vpLayout.JavaBin,
		"-Xms256m",
		"-Xmx768m",
		"-Djava.awt.headless=true",
		"-Duser.home="+isolatedHome.TempHome,
		"-cp", classpath,
		"com.vp.cmd.Plugin",
		"-project", projectCopy,
		"-pluginid", vpPluginID,
		"-pluginargs", pluginArgs,
	)
	cmd.Dir = vpLayout.BinDir
	cmd.Env = append(
		os.Environ(),
		fmt.Sprintf("VP_MCP_PORT=%d", port),
		fmt.Sprintf("VP_MCP_SHUTDOWN_TOKEN=%s", token),
	)
	if isolatedHome.XDGConfigHome != "" {
		cmd.Env = append(cmd.Env, "XDG_CONFIG_HOME="+isolatedHome.XDGConfigHome)
	}
	cmd.Stdout = e.headlessLog
	cmd.Stderr = e.headlessLog

	if err := cmd.Start(); err != nil {
		return fmt.Errorf("start headless Visual Paradigm CLI: %w", err)
	}

	e.headlessCmd = cmd
	e.headlessDone = make(chan error, 1)
	go func() {
		e.headlessDone <- cmd.Wait()
	}()

	if err := e.waitForHeadlessReady(); err != nil {
		e.stopHeadless()
		return fmt.Errorf("%w\n--- VP CLI output ---\n%s", err, e.headlessLog.String())
	}
	return nil
}

func (e *e2eEnv) waitForHeadlessReady() error {
	deadline := time.Now().Add(headlessStartTimeout)
	httpClient := &http.Client{Timeout: 2 * time.Second}

	for time.Now().Before(deadline) {
		select {
		case waitErr := <-e.headlessDone:
			e.headlessCmd = nil
			return fmt.Errorf("headless Visual Paradigm exited before becoming ready (err=%v)", waitErr)
		default:
		}

		resp, err := httpClient.Get(e.baseURL + "/health")
		if err == nil {
			var status vpclient.HealthStatus
			decodeErr := json.NewDecoder(resp.Body).Decode(&status)
			_ = resp.Body.Close()
			if resp.StatusCode == http.StatusOK && decodeErr == nil && status.Status == "ok" && status.ProjectLoaded {
				return nil
			}
		}
		time.Sleep(500 * time.Millisecond)
	}

	return fmt.Errorf("timed out after %s waiting for headless bridge at %s/health", headlessStartTimeout, e.baseURL)
}

func (e *e2eEnv) stopHeadless() {
	if e.headlessCmd == nil {
		return
	}

	if e.baseURL != "" && e.shutdownToken != "" {
		req, err := http.NewRequest(http.MethodPost, e.baseURL+"/shutdown", nil)
		if err == nil {
			req.Header.Set(shutdownTokenHeader, e.shutdownToken)
			client := &http.Client{Timeout: 3 * time.Second}
			resp, reqErr := client.Do(req)
			if reqErr == nil {
				_ = resp.Body.Close()
			}
		}
	}

	select {
	case <-e.headlessDone:
		e.headlessCmd = nil
		return
	case <-time.After(headlessStopTimeout):
	}

	if e.headlessCmd.Process != nil {
		_ = e.headlessCmd.Process.Kill()
		select {
		case <-e.headlessDone:
		case <-time.After(3 * time.Second):
		}
	}
	e.headlessCmd = nil
}

func (e *e2eEnv) dumpHeadlessLog() {
	if e.headlessLog == nil {
		return
	}
	output := strings.TrimSpace(e.headlessLog.String())
	if output == "" {
		fmt.Fprintln(os.Stderr, "\n--- Headless VP CLI output (empty) ---")
		return
	}
	fmt.Fprintf(os.Stderr, "\n--- Headless VP CLI output ---\n%s\n--- End Headless VP CLI output ---\n", output)
}

func buildVPClasspath() string {
	entries := []string{
		".",
		"../lib/vpplatform.jar",
		"../lib/jniwrap.jar",
		"../lib/winpack.jar",
		"../ormlib/orm.jar",
		"../ormlib/orm-core.jar",
	}
	for i := 1; i <= 20; i++ {
		entries = append(entries, fmt.Sprintf("../lib/lib%02d.jar", i))
	}
	return strings.Join(entries, string(os.PathListSeparator))
}

func allocateLoopbackPort() (int, error) {
	ln, err := net.Listen("tcp", "127.0.0.1:0")
	if err != nil {
		return 0, err
	}
	defer ln.Close()
	addr, ok := ln.Addr().(*net.TCPAddr)
	if !ok {
		return 0, fmt.Errorf("unexpected listener address type %T", ln.Addr())
	}
	return addr.Port, nil
}

func randomHexToken(numBytes int) (string, error) {
	buf := make([]byte, numBytes)
	if _, err := rand.Read(buf); err != nil {
		return "", err
	}
	return hex.EncodeToString(buf), nil
}

func copyFile(src, dst string) error {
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

func isTruthy(raw string) bool {
	switch strings.ToLower(strings.TrimSpace(raw)) {
	case "1", "true", "yes", "on":
		return true
	default:
		return false
	}
}

func requireBridgeOnline(t *testing.T) {
	t.Helper()
	if testEnv.offlineReason != "" {
		if testEnv.skipIfOffline {
			t.Skip(testEnv.offlineReason)
		}
		t.Fatal(testEnv.offlineReason)
	}
}

func requireWriteAllowed(t *testing.T) {
	t.Helper()
	requireBridgeOnline(t)
	if testEnv.mode == "headless" {
		return
	}
	if !isTruthy(os.Getenv("VP_E2E_ALLOW_WRITE")) {
		t.Skip("skipping write E2E test in live mode; set VP_E2E_ALLOW_WRITE=1 or pass --allow-write to scripts/run-e2e.sh to opt in")
	}
}

func connectStdioSession(t *testing.T) (*mcp.ClientSession, func()) {
	t.Helper()
	return connectStdioSessionWithArgs(t)
}

func connectStdioSessionWithArgs(t *testing.T, args ...string) (*mcp.ClientSession, func()) {
	t.Helper()

	ctx, cancel := context.WithTimeout(context.Background(), mcpCallTimeout)
	defer cancel()

	cmd := exec.Command(testEnv.binPath, args...)
	cmd.Env = append(
		os.Environ(),
		vpclient.EnvBridgeURL+"="+testEnv.baseURL,
		"VP_MCP_READ_ONLY=false",
	)

	var stderrBuf bytes.Buffer
	cmd.Stderr = &stderrBuf

	transport := &mcp.CommandTransport{
		Command:           cmd,
		TerminateDuration: 3 * time.Second,
	}

	client := mcp.NewClient(&mcp.Implementation{
		Name:    "vp-mcp-e2e-client",
		Version: "1.0.0",
	}, nil)

	session, err := client.Connect(ctx, transport, nil)
	if err != nil {
		t.Fatalf("failed to connect to vp-mcp over stdio (%s %v): %v\nstderr:\n%s", testEnv.binPath, args, err, stderrBuf.String())
	}

	cleanup := func() {
		if err := session.Close(); err != nil {
			t.Logf("warning: closing stdio session returned error: %v", err)
		}
	}
	return session, cleanup
}

func extractToolText(t *testing.T, res *mcp.CallToolResult) string {
	t.Helper()
	if res == nil || len(res.Content) == 0 {
		t.Fatalf("expected non-empty CallToolResult.Content")
	}
	tc, ok := res.Content[0].(*mcp.TextContent)
	if !ok {
		t.Fatalf("expected *mcp.TextContent, got %T", res.Content[0])
	}
	return tc.Text
}
