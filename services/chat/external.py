"""External-intelligence provider interface (FOUNDATION ONLY: nothing here performs a network request).

Every provider must return a ProviderResult with status, source, timestamp, evidence, confidence, privacy implications and an
error state. Nothing a provider returns becomes trusted automatically: results are ordinary Evidence objects that go through the
same fusion, and a provider that did not run is reported as not used in the analysis coverage.

Privacy modes: LOCAL_ONLY never sends a URL anywhere. ENHANCED requires an explicit, informed user opt-in per request and is not
enabled in any deployment today (docs/EXTERNAL_INTELLIGENCE_ROADMAP.md).
"""
from __future__ import annotations

from abc import ABC, abstractmethod
from dataclasses import dataclass, field
from datetime import datetime, timezone
from enum import Enum
from typing import Literal

from services.analysis.evidence.models import Evidence


class PrivacyMode(str, Enum):
    LOCAL_ONLY = "local_only"
    ENHANCED = "enhanced"


ProviderStatus = Literal["completed", "disabled", "refused_privacy", "error", "timeout"]


@dataclass
class ProviderResult:
    source: str
    status: ProviderStatus
    timestamp: datetime = field(default_factory=lambda: datetime.now(timezone.utc))
    evidence: list[Evidence] = field(default_factory=list)
    confidence: float = 0.0
    privacy_implications: str = ""
    error: str | None = None


class ExternalIntelligenceProvider(ABC):
    name = "abstract"
    #: What leaves the machine if this provider runs (shown to the user before an ENHANCED check).
    privacy_implications = "Unknown."
    sends_url_to_third_party = True

    @abstractmethod
    def lookup(self, url: str) -> ProviderResult: ...


class DisabledProvider(ExternalIntelligenceProvider):
    """The only implementation shipped: reports that external intelligence did not run."""
    name = "disabled"
    sends_url_to_third_party = False
    privacy_implications = "No data leaves TrustShield."

    def lookup(self, url: str) -> ProviderResult:
        return ProviderResult(source=self.name, status="disabled", privacy_implications=self.privacy_implications,
                              error="External intelligence is not enabled in this deployment.")


# ---- Documented adapter shapes for future domain-metadata providers (docs/EXTERNAL_INTELLIGENCE_ROADMAP.md). Each performs
# NO network request today: `lookup` unconditionally returns "disabled", identically to DisabledProvider. They exist only so a
# future implementation has a typed home with its privacy disclosure already written, and so `run_providers`' opt-in gating is
# exercised the same way for every capability before any of them is ever allowed to make a real request.

class DnsMetadataProvider(ExternalIntelligenceProvider):
    """Planned: public DNS record lookups for the URL's host (A/AAAA/MX/TXT). No page content, no third-party page fetch."""
    name = "dns_metadata"
    sends_url_to_third_party = True  # the hostname is sent to a public resolver
    privacy_implications = "Would disclose the hostname (not the full URL or its query string) to a public DNS resolver."

    def lookup(self, url: str) -> ProviderResult:
        return ProviderResult(source=self.name, status="disabled", privacy_implications=self.privacy_implications,
                              error="DNS metadata lookup is not implemented; adapter shape only.")


class DomainRegistrationProvider(ExternalIntelligenceProvider):
    """Planned: RDAP/WHOIS-style registration metadata (domain age, registrar) for the URL's registered domain."""
    name = "domain_registration"
    sends_url_to_third_party = True
    privacy_implications = "Would disclose the registered domain (not the full URL) to a public RDAP/WHOIS service."

    def lookup(self, url: str) -> ProviderResult:
        return ProviderResult(source=self.name, status="disabled", privacy_implications=self.privacy_implications,
                              error="Domain registration lookup is not implemented; adapter shape only.")


class TlsCertificateProvider(ExternalIntelligenceProvider):
    """Planned: TLS certificate metadata (issuer, issuance date) via a direct handshake to the host, no page fetch."""
    name = "tls_certificate"
    sends_url_to_third_party = True  # a TLS handshake to the host itself
    privacy_implications = "Would connect directly to the destination host to read its certificate; no page content is fetched."

    def lookup(self, url: str) -> ProviderResult:
        return ProviderResult(source=self.name, status="disabled", privacy_implications=self.privacy_implications,
                              error="TLS certificate lookup is not implemented; adapter shape only.")


def run_providers(providers: list[ExternalIntelligenceProvider], url: str, mode: PrivacyMode, user_opted_in: bool) -> list[ProviderResult]:
    """Runs providers only when the privacy mode and an explicit opt-in allow it; otherwise reports why nothing ran."""
    results = []
    for provider in providers:
        if provider.sends_url_to_third_party and not (mode is PrivacyMode.ENHANCED and user_opted_in):
            results.append(ProviderResult(source=provider.name, status="refused_privacy", privacy_implications=provider.privacy_implications,
                                          error="Not run: this provider would disclose the URL to a third party and no explicit opt-in was given."))
            continue
        try:
            results.append(provider.lookup(url))
        except Exception as exc:
            results.append(ProviderResult(source=provider.name, status="error", error=type(exc).__name__))
    return results
