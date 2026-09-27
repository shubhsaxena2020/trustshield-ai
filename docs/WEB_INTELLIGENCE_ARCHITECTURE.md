# Web intelligence architecture (future; not built, not deployed)

**Status: architecture only.** `ENABLE_WEB_SANDBOX` stays `false` everywhere. Nothing in this document is wired into the API.

## Target architecture
```
TrustShield on Vercel (stateless, public)
        |  authenticated job submission (per-job identity, signed)
        v
Job queue / broker (outside Vercel's public request path)
        |
        v
Disposable isolated Linux runtime (one job, then destroyed)
        |  egress ONLY through:
        v
Restricted egress proxy: public-address-only, DNS-rebinding revalidation on every redirect hop,
private/loopback/link-local/cloud-metadata ranges blocked, allowed schemes http/https only
        |
        v
Headless Playwright: JS execution allowed for rendering only; downloads disabled; form submission
blocked; WebRTC disabled; no persistent storage; wall-clock, CPU and memory quotas; process limits
        |
        v
Structured evidence extraction only (title, visible text, redirect chain, TLS cert summary, timing) —
no raw HTML/JS/binary returned
        |
        v
TrustShield evidence engine (ordinary Evidence objects; same fusion as every other signal)
```

## Required protections before this is ever enabled
SSRF defense (the same public-address revalidation TrustShield's static URL analysis already does, applied again after every
redirect); DNS-rebinding protection (re-resolve and re-check on each hop, not once at job start); blocked ranges: private,
loopback, link-local, and cloud metadata (169.254.169.254 and equivalents); authenticated jobs bound to a request identity;
per-job CPU/memory quotas and a hard wall-clock timeout; download size limits; form/action and navigation-away blocking;
WebRTC disabled (prevents local-network probing via ICE); guaranteed runtime cleanup even on crash; no code execution beyond
Playwright's own rendering (no shell, no arbitrary binaries).

## Relationship to the existing sandbox code
The dev-only sandbox code already in the repo (`ENABLE_WEB_SANDBOX`) is a smaller-scoped predecessor of this design and stays
disabled in every deployed environment. Building the isolated-runtime version above is future work requiring its own
infrastructure (a queue, a disposable-VM provider) that does not exist in the current all-Vercel deployment, and a fresh
adversarial security review before any enablement, per the standing user directive.
