# Security Policy

## Security Model

`vp-mcp-bridge` is designed as a **local-only developer tool** connecting an MCP client running on your workstation to a local Visual Paradigm Desktop instance.

### Loopback-Only Binding

- The Java plugin HTTP server (`LoopbackHttpServer`) binds strictly to the loopback interface (`127.0.0.1`, default port `19876`, configurable via `-Dvp.bridge.port`, `VP_MCP_PORT`, or `VP_BRIDGE_PORT`).
- It never binds to `0.0.0.0` or any external network interface, so it is not reachable from other hosts on the network.

### Browser / CSRF Mitigation

- Any HTTP request that includes an `Origin` header is unconditionally rejected with `403 Forbidden`. This prevents malicious web pages open in a local browser from issuing cross-origin requests against the local bridge.
- Request headers are capped at 16 KB, request bodies are capped at 1 MB (`413 Payload Too Large`), and socket reads enforce a 5-second timeout.

### Local-User Trust Boundary

- There is **no authentication** between local processes running on the same machine as the same OS user (or any local process able to connect to `127.0.0.1:19876`).
- Treat the local bridge port as trusted only within your local user session. Do not forward or expose the bridge port over SSH tunnels, container port mappings, or reverse proxies to untrusted networks or users.

### Headless Shutdown Endpoint (`POST /shutdown`)

- In normal **GUI mode**, the `POST /shutdown` endpoint is disabled and returns `404 Not Found`.
- In **headless E2E mode**, `POST /shutdown` is enabled only when configured with a per-run secret token (`VP_MCP_SHUTDOWN_TOKEN`), which must be sent in the `X-VP-Bridge-Shutdown-Token` request header and is verified using a constant-time comparison (`MessageDigest.isEqual`). Requests with a missing or invalid token are rejected with `403 Forbidden`.

## Safe Usage Guidelines

- **Use Read-Only Mode by default for analysis:** Start the MCP server with `--read-only` or set `VP_MCP_READ_ONLY=true` (or `1`) whenever you only need to inspect diagrams and models. In read-only mode, write tools are not registered with the MCP server at all.
- **Destructive Delete Safeguard (`confirm=true`):** `vp_delete_element` permanently deletes a model element, its child elements, and all of its diagram views. Calls without `confirm=true` are rejected with an impact summary detailing how many child elements and diagram views would be affected.
- **Back up `.vpp` project files:** Each write operation executes inside a Visual Paradigm project transaction on the Swing EDT, but the Visual Paradigm 18.1 Open API does not expose programmatic rollback or custom Undo labels. Always save and back up your `.vpp` project files (or keep them under version control) before running write tools or bulk edits.

## Reporting a Vulnerability

Please **do not** report security vulnerabilities through public GitHub issues, discussions, or pull requests.

Instead, report vulnerabilities privately via **GitHub Security Advisories** ("Report a vulnerability" in the repository's **Security** tab). Please include:

- A clear description of the vulnerability and its potential impact.
- Step-by-step reproduction instructions or a minimal proof of concept.
- The affected component(s) (Java plugin, Go MCP server, or scripts) and version/commit.

We will acknowledge receipt and work with you to investigate, fix, and coordinate disclosure.
