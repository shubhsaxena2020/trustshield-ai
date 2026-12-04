# TrustShield browser extension (Chrome MV3)

A local-first Chrome extension that tells you whether the site you're on is safe. Three tiers — **Allow**
(default), **Warn** (dismissable interstitial banner), **Block** (full-page interstitial, always
reversible) — computed from a built-in official-domain allowlist, local heuristics, and (optionally) the
TrustShield API. See `../work/finals/w5-extension/CONTRACT.md` for the full integration contract and
`../docs/finals/MISSION.md` (section "W5") for product rationale. See `PRIVACY.md` for exactly what data
this extension reads and transmits.

## Loading it unpacked in Chrome

1. Open `chrome://extensions`.
2. Turn on **Developer mode** (top-right toggle).
3. Click **Load unpacked** and select this `extension/` folder (the one containing `manifest.json` — not
   a subfolder of it). Chrome reads the manifest and loads the background service worker, content scripts,
   popup, and options pages directly from source; there is no build step required for day-to-day
   development.
4. After editing a background/service-worker file, click the refresh icon on the extension's card in
   `chrome://extensions` to restart it. After editing a content script (`markers.js`, `banner.js`), also
   reload the page you're testing on — content scripts only re-inject on a fresh page load.

`manifest.json` itself is written by the integration coordinator once every module has landed (see
`manifest.SAMPLE.json` in this folder for what each piece needs wired into it). Until that file exists,
Chrome cannot load this folder unpacked yet.

## Building the distributable zip

```sh
python extension/build.py
```

Run from the repo root once `extension/manifest.json` exists. `build.py` is a standalone stdlib-only
script (just `zipfile`/`pathlib`/`sys` — no dependencies, no `zip` CLI needed) that:

- walks `extension/src/**` recursively and adds every file it finds, plus `extension/manifest.json`;
- excludes `extension/tests/`, `extension/CONTRACT.md`, and `extension/manifest.SAMPLE.json`;
- creates `extension/dist/` if it doesn't exist yet;
- writes `extension/dist/trustshield-extension.zip`;
- prints the output path and the number of files written.

The file list is computed by walking the directory at build time, not hardcoded, so it keeps working as
new modules land under `src/`.

## Running the tests

Tests live entirely under `extension/tests/` (written by child 8 / the coordinator) and are self-contained
there — see that directory for exact invocation once it lands. Broadly, expect two kinds:

- **Unit tests** for the pure-logic modules (`domain.js`, `allowlist.js`, `signals.js`, `decision.js`,
  `apiClient.js`, `storageManager.js`, `rulesManager.js`, `offline_bundle.js`) using Node's built-in
  `node:test` runner — no new npm dependency needed, it ships with Node 24. Typically invoked as
  `node --test <path-under-extension/tests>`.
- **End-to-end tests** using Playwright against a real, persistent, unpacked-extension browser context
  plus local HTTP fixture pages, also self-contained under `extension/tests/`. Typically invoked as
  `npx playwright test <path-under-extension/tests>` once Playwright is installed.

This README does not claim any test has passed — only how to run them once they exist; test authorship and
results belong to child 8 and the coordinator's acceptance pass.

## Architecture overview

- **`src/shared/constants.js`** — shared tiers (`TIER.ALLOW/WARN/BLOCK`), the runtime message-type map
  (`MSG`), score thresholds, the severity-weight table, and the default `chrome.storage.local` shape. Pure
  data, no `chrome.*` calls. Every module below is a classic script with the same dual
  CommonJS/global-export footer, so the background service worker can `importScripts()` them directly and
  Node tests can `require()` them with no bundler.
- **`src/shared/domain.js`** + **`src/allowlist/allowlist.js`** — URL parsing / registered-domain
  extraction, and the official-domain + habit-trust + manual allow/block allowlist that `decision.js`
  consults first (official/habit-trusted/manually-allowed sites are never blocked, full stop).
- **`src/risk/signals.js`**, **`src/risk/apiClient.js`**, **`src/risk/decision.js`** — offline heuristic
  evidence (synchronous, no network), the TrustShield API call (sends only the registered domain, never
  the real path/query/fragment — see `PRIVACY.md`), and the noisy-OR scoring policy that combines both into
  the final `allow`/`warn`/`block` tier.
- **`src/offline/offline_bundle.js`** (this package, child 1) — a small, hand-curated, zero-network
  dataset: official brand domains mirrored from `services/analysis/url_analysis/brands.py`, plus a short
  list of clearly-labeled example/synthetic suspicious patterns. Lets `signals.js`/`allowlist.js` and
  offline mode work with no network access at all, and gives the test suite known fixtures to exercise.
- **`src/storage/storageManager.js`** — the only code that touches `chrome.storage.local` (settings,
  manual allow/block lists, habit-trust visit days, per-site marker-pause flags); self-heals onto
  `constants.js`'s default shape on first run or schema drift. Backs the popup and options UIs.
- **`src/popup/`** / **`src/options/`** — the toolbar popup (current tab's tier/score, quick allow/block)
  and the options page (API URL, offline-mode toggle, the opt-in "scan my saved sites" permission flow,
  manual allow/block list management).
- **`src/warn/banner.js`** + **`src/block/block.{html,js,css}`** — the WARN interstitial banner (content
  script, pull-based: asks the background worker for tab status on load) and the BLOCK full-page
  interstitial (`tabs.update()` navigation target), both with a one-click, persisted way back to normal
  browsing.
- **`src/content/markers.js`** — content script that adds reversible **sibling** DOM markers next to
  suspicious links/ads (never edits or removes the page's own content), with a per-site pause control.
- **`src/rules/`** — the `declarativeNetRequest` static ruleset, its licence notes, and
  `rulesManager.js`'s wrapper for toggling it and adding per-domain block redirects.
- **`src/background/background.js`** (coordinator, written last) — the service worker entry point that
  `importScripts()`s every module above and wires the runtime message protocol between them.
