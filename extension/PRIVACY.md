# TrustShield Extension — Privacy Statement

This describes exactly what the TrustShield browser extension reads, stores, and transmits, matching the
actual code paths in `extension/src/` and the integration contract in
`work/finals/w5-extension/CONTRACT.md`. It is not marketing copy — every claim below names the file/function
that makes it true.

## Summary

- The only thing this extension ever sends off your device is the **registered domain** of the page you're
  on (e.g. `example.com`) — never the full URL, path, query string, fragment, cookie values, page content,
  or form/input values.
- That domain goes to exactly one place: the TrustShield API you've configured. That API may itself check
  the domain against Google Safe Browsing. No other third party ever receives anything from this
  extension.
- History/bookmarks are read only if you explicitly opt in from Options, and even then only domain names
  are used, locally, batch by batch — never full saved URLs, never transmitted beyond the same
  registered-domain check described above.

## What is sent off your device, and to where

`apiClient.js#checkDomain(registeredDomainUrl, apiBaseUrl, timeoutMs)` is the only network call this
extension makes. It sends:

```
POST {apiBaseUrl}/api/v1/analyze/url
{ "url": "https://example.com/" }
```

— exactly `` `${scheme}://${registeredDomain}/` ``, produced by `domain.js#registeredDomainOnlyUrl`. It
never sends the real path, query string, or fragment of the page you're actually on. This is stricter than
the TrustShield web app's own "paste a link" feature, precisely because the extension sees *every* page you
visit — only the bare registered domain may ever leave your device.

`apiBaseUrl` defaults to `http://localhost:8000` (a local development API) and is a setting you control
from Options. The response (a risk score / evidence categories) is used only to compute a tier for that
domain locally; nothing from it is forwarded anywhere else. Network failures and timeouts are treated as
"unknown" (`{ok: false, error}`) — the extension never throws, never guesses a score, and never blocks a
site just because the API was unreachable.

If you later point `apiBaseUrl` at an HTTPS deployment outside `localhost`/`127.0.0.1`, the extension asks
Chrome for that specific host's permission at the moment you save the setting
(`optional_host_permissions: ["https://*/*"]`) — it does not have broad network access by default.

**Offline mode**: turning on "Offline mode" in Options (or the API being unreachable) makes the extension
perform **zero network calls**. Every decision is computed locally from `signals.js`'s heuristics plus the
bundled `offline_bundle.js` dataset only.

## What is never read or sent, under any setting

- Page text or DOM content, beyond the link addresses/text described below.
- Form fields or input values — no content script in this extension reads an `<input>`, `<textarea>`, or
  any form data, ever.
- Cookie values. Nothing in this extension reads cookies at all.
- The full URL, path, query string, or fragment of any page you visit.
- The contents of your browsing history or bookmarks, beyond domain names, and only if you've opted in
  (see below).
- Anything, to anyone, other than the one configured TrustShield API endpoint.

## Content scripts — exactly what they do on a page

Two content scripts match `http://*/*` and `https://*/*`. That broad match is required so a marker or a
warning can appear on any site you visit — it does not mean broad data collection; each script does one
narrow, specific thing:

- **`markers.js`** reads link `href` attributes and visible link text only, to classify individual links/ads
  as suspicious or not. It never reads form fields, input values, or unrelated page text. When it flags a
  link, it inserts a **sibling** DOM node next to the original element — it never edits, hides, or removes
  anything the page or the user put there. A per-site pause control removes all current markers immediately
  and is fully reversible: turning the pause back off re-scans the page and re-adds them. Everything
  `markers.js` reads stays local to the page's own DOM and the data already stored in
  `chrome.storage.local` / the bundled offline data — none of it is ever sent anywhere.
- **`banner.js`** (the WARN interstitial) does not read the page at all. On load it sends
  `chrome.runtime.sendMessage({type: MSG.GET_TAB_STATUS})` to ask the background service worker for a
  status it already computed for that tab, and renders a banner only if the reply's tier is `warn`. It is
  a no-op on `allow`/`block`.

## Optional "scan my saved sites" (history / bookmarks)

`history` and `bookmarks` are **optional permissions** — Chrome does not grant either to this extension on
install, and the extension does not request them automatically. They are requested, via
`chrome.permissions.request(...)`, only at the exact moment you turn the "scan my saved sites" toggle on in
Options. If you never turn that on, this extension never has access to your history or bookmarks.

Once enabled:

- History/bookmark entries are read **locally, in batches**, to extract their domain names only.
- Each domain is checked through the exact same path as any page you navigate to (registered-domain-only,
  via `apiClient.checkDomain`) — the full saved URL is never transmitted. It is kept only in local memory
  long enough to show you, in the extension's own results list, *which* saved entry was flagged.
- You can turn the toggle off again at any time; the extension stops reading history/bookmarks immediately,
  and Chrome lets you revoke the granted permission entirely from `chrome://extensions`.

## What is stored, and where

All extension state lives in `chrome.storage.local` — on your device only, never synced to any TrustShield
server or account:

- Settings: offline-mode flag, configured API URL, the saved-sites-scan toggle, habit-trust thresholds.
- Your manual allow-list and block-list: registered domains you've explicitly added, with how they got
  added (e.g. "manual" vs. "unblock").
- Habit-trust records: for each registered domain, the set of distinct **calendar-day strings** (not full
  timestamps, not URLs) you've visited it on within the trailing trust window — used only to decide whether
  a site you visit often enough should never be blocked again. A domain is only ever credited a
  habit-trust day on a visit that resolved to `allow` or `warn` — never on a visit that resolved to `block`,
  so a site being actively blocked cannot "age into" trust just by being visited repeatedly.
- Which sites you've paused the visual markers on.

None of this is transmitted anywhere by this extension; it is read and written only on your own device.

## Built-in allowlist and offline data (`offline_bundle.js`)

This extension ships with a small, hand-curated, zero-network dataset:

- A mirror of the same official bank/platform domains the TrustShield backend uses
  (`services/analysis/url_analysis/brands.py`) — so you are never warned or blocked when you're actually on
  your bank's, your college's, or a major platform's real site.
- A short list of clearly-labeled **example/synthetic** suspicious patterns (free-hosting subdomains,
  lookalike substrings) used only for offline-mode heuristic testing. This is explicitly not a live or
  exhaustive phishing feed, and is never presented to you as a verdict by itself.

## Permissions this extension requests, and why

| Permission | Why |
|---|---|
| `storage` | Save settings/allow-block lists/habit data locally, on-device (`chrome.storage.local`). |
| `tabs` | Know which tab/URL to evaluate so the popup and interstitials reflect the right page. |
| `webNavigation` | Detect navigations so a domain can be evaluated as a page loads. |
| `declarativeNetRequest` | Apply blocklist rulesets and per-domain block-redirects locally; this never reads request bodies or page content. |
| `http://localhost:8000/*`, `http://127.0.0.1:8000/*` (host permissions) | Reach the local development TrustShield API. |
| `history`, `bookmarks` (optional) | Requested only after you opt in to "scan my saved sites"; used to read domain names locally. |
| `https://*/*` (optional host permission) | Requested only if/when you point the API URL at a custom HTTPS deployment from Options. |

This extension requests nothing beyond the permissions in this table.
