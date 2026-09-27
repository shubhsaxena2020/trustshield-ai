"""Integrity for the client-held conversation context, with graceful key rotation.

The server keeps no conversation, so the browser sends the previous analysis back with a signature the server issued. A context
whose signature does not verify is ignored (the message is then analysed as new content), so a caller cannot forge risk, evidence or
capability fields and have follow-up answers built on them.

Key rotation: signing always uses the *current* key. Verification accepts the current key or, if configured, exactly one previous
key — so rotating TRUSTSHIELD_CONTEXT_SECRET does not invalidate every context already in a user's browser at the moment of
rotation. The previous key is never used to sign new contexts, and there is no unbounded key ring: only "current" and "previous"
exist, and dropping TRUSTSHIELD_CONTEXT_PREVIOUS_SECRET retires the old key entirely.

Environment:
  TRUSTSHIELD_CONTEXT_KEY_VERSION           current key's version tag (any short string; default "1")
  TRUSTSHIELD_CONTEXT_SECRET                current key's secret
  TRUSTSHIELD_CONTEXT_PREVIOUS_KEY_VERSION   previous key's version tag (optional)
  TRUSTSHIELD_CONTEXT_PREVIOUS_SECRET        previous key's secret (optional; ignored if no version tag is set)

Without TRUSTSHIELD_CONTEXT_SECRET each process falls back to its own random per-process key (as before), so a context signed by
another instance is simply ignored rather than trusted or erroring.
"""
from __future__ import annotations

import hashlib
import hmac
import os
import secrets

from services.chat.contract import ChatAnalysis

_PROCESS_KEY = secrets.token_bytes(32)
_PROCESS_VERSION = "process-" + secrets.token_hex(4)
_MAX_VERSION_LEN = 32
_MAX_SIGNATURE_LEN = 128


def _clean_version(raw: str) -> str:
    """A version tag can never itself contain the "version:mac" separator or exceed the length checked in verify()."""
    return raw.strip().replace(":", "")[:_MAX_VERSION_LEN]


def _current() -> tuple[str, bytes]:
    secret = os.environ.get("TRUSTSHIELD_CONTEXT_SECRET", "")
    if not secret:
        return _PROCESS_VERSION, _PROCESS_KEY
    version = _clean_version(os.environ.get("TRUSTSHIELD_CONTEXT_KEY_VERSION", "1")) or "1"
    return version, secret.encode()


def _previous() -> tuple[str, bytes] | None:
    version = _clean_version(os.environ.get("TRUSTSHIELD_CONTEXT_PREVIOUS_KEY_VERSION", ""))
    secret = os.environ.get("TRUSTSHIELD_CONTEXT_PREVIOUS_SECRET", "")
    if not version or not secret:
        return None
    return version, secret.encode()


def _mac(key: bytes, payload: bytes) -> str:
    return hmac.new(key, payload, hashlib.sha256).hexdigest()


def sign(analysis: ChatAnalysis) -> str:
    version, key = _current()
    payload = analysis.model_dump_json().encode()
    return f"{version}:{_mac(key, payload)}"


_LEGACY_MAC_LEN = 64  # sha256 hex digest length; the pre-rotation format was a bare MAC with no "version:" prefix


def verify(analysis: ChatAnalysis, signature: str) -> bool:
    """Accepts the current key, or the one configured previous key. Rejects malformed, empty, unknown-version, or tampered input.

    Also accepts the pre-rotation bare-MAC format (no "version:" prefix) against the CURRENT key only, so a rollout of this
    module does not silently invalidate every context a browser already holds from before rotation existed. A bare-format
    signature is never produced by `sign()` — only the versioned format is — so this is read-compatibility only, not a second
    signing scheme.
    """
    if not signature or len(signature) > _MAX_SIGNATURE_LEN:
        return False
    if ":" not in signature:
        if len(signature) != _LEGACY_MAC_LEN or not all(c in "0123456789abcdef" for c in signature.lower()):
            return False
        _, current_key = _current()
        return hmac.compare_digest(_mac(current_key, analysis.model_dump_json().encode()), signature)
    version, _, mac = signature.partition(":")
    if not version or not mac or len(version) > _MAX_VERSION_LEN:
        return False
    payload = analysis.model_dump_json().encode()
    for candidate_version, candidate_key in filter(None, (_current(), _previous())):
        if hmac.compare_digest(version, candidate_version):
            return hmac.compare_digest(_mac(candidate_key, payload), mac)
    return False  # signed by neither the current nor the configured previous key: unknown key, reject
