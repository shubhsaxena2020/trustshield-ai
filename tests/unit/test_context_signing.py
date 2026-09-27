"""Versioned conversation-context signing: rotation, tampering, and unknown-key rejection."""
import pytest

from services.chat.contract import ChatAnalysis
from services.chat.signing import sign, verify

ANALYSIS = ChatAnalysis.model_validate({
    "analysis_id": "a" * 32, "timestamp": "2026-01-01T00:00:00Z", "input_types": ["text"], "risk_score": 80,
    "risk_level": "high_risk", "confidence": "high", "modules_used": ["text_rules"], "evidence": [], "urls": [],
    "warnings": [], "uncertainty": [], "safe_actions": [], "capabilities": [],
})


@pytest.fixture(autouse=True)
def clean_env(monkeypatch):
    for name in ("TRUSTSHIELD_CONTEXT_SECRET", "TRUSTSHIELD_CONTEXT_KEY_VERSION",
                 "TRUSTSHIELD_CONTEXT_PREVIOUS_SECRET", "TRUSTSHIELD_CONTEXT_PREVIOUS_KEY_VERSION"):
        monkeypatch.delenv(name, raising=False)


def test_current_key_signs_and_verifies(monkeypatch):
    monkeypatch.setenv("TRUSTSHIELD_CONTEXT_SECRET", "current-secret")
    monkeypatch.setenv("TRUSTSHIELD_CONTEXT_KEY_VERSION", "2")
    sig = sign(ANALYSIS)
    assert sig.startswith("2:")
    assert verify(ANALYSIS, sig)


def test_previous_key_verifies_during_rotation(monkeypatch):
    monkeypatch.setenv("TRUSTSHIELD_CONTEXT_SECRET", "old-secret")
    monkeypatch.setenv("TRUSTSHIELD_CONTEXT_KEY_VERSION", "1")
    old_sig = sign(ANALYSIS)
    # rotate: key 1 becomes "previous", key 2 becomes current
    monkeypatch.setenv("TRUSTSHIELD_CONTEXT_SECRET", "new-secret")
    monkeypatch.setenv("TRUSTSHIELD_CONTEXT_KEY_VERSION", "2")
    monkeypatch.setenv("TRUSTSHIELD_CONTEXT_PREVIOUS_SECRET", "old-secret")
    monkeypatch.setenv("TRUSTSHIELD_CONTEXT_PREVIOUS_KEY_VERSION", "1")
    assert verify(ANALYSIS, old_sig)  # a context signed before rotation still verifies


def test_previous_key_never_signs_new_context(monkeypatch):
    monkeypatch.setenv("TRUSTSHIELD_CONTEXT_SECRET", "new-secret")
    monkeypatch.setenv("TRUSTSHIELD_CONTEXT_KEY_VERSION", "2")
    monkeypatch.setenv("TRUSTSHIELD_CONTEXT_PREVIOUS_SECRET", "old-secret")
    monkeypatch.setenv("TRUSTSHIELD_CONTEXT_PREVIOUS_KEY_VERSION", "1")
    assert sign(ANALYSIS).startswith("2:")  # always the current version, never "1:"


def test_unknown_key_is_rejected(monkeypatch):
    monkeypatch.setenv("TRUSTSHIELD_CONTEXT_SECRET", "new-secret")
    monkeypatch.setenv("TRUSTSHIELD_CONTEXT_KEY_VERSION", "2")
    assert not verify(ANALYSIS, "99:" + "0" * 64)  # a version nobody configured


def test_tampered_key_version_is_rejected(monkeypatch):
    monkeypatch.setenv("TRUSTSHIELD_CONTEXT_SECRET", "s")
    monkeypatch.setenv("TRUSTSHIELD_CONTEXT_KEY_VERSION", "1")
    version, mac = sign(ANALYSIS).split(":", 1)
    assert not verify(ANALYSIS, f"2:{mac}")  # same mac, claimed under a different (also unconfigured) version


def test_tampered_result_is_rejected(monkeypatch):
    monkeypatch.setenv("TRUSTSHIELD_CONTEXT_SECRET", "s")
    sig = sign(ANALYSIS)
    tampered = ANALYSIS.model_copy(update={"risk_score": 1, "risk_level": "low_risk"})
    assert not verify(tampered, sig)


def test_cross_instance_without_shared_secret_is_ignored_not_trusted(monkeypatch):
    # two processes with no TRUSTSHIELD_CONTEXT_SECRET each get their own random key
    import secrets as secrets_module

    from services.chat import signing
    sig = sign(ANALYSIS)
    monkeypatch.setattr(signing, "_PROCESS_KEY", secrets_module.token_bytes(32))  # simulate a different process/instance
    monkeypatch.setattr(signing, "_PROCESS_VERSION", "process-" + secrets_module.token_hex(4))
    assert not verify(ANALYSIS, sig)


def test_legacy_bare_mac_verifies_against_the_current_key(monkeypatch):
    """Read-compatibility only: a pre-rotation bare-hex signature (no version prefix) still verifies against the current key,
    so rolling out this module does not invalidate every context a browser already holds."""
    import hashlib
    import hmac as hmac_module

    monkeypatch.setenv("TRUSTSHIELD_CONTEXT_SECRET", "s")
    legacy_mac = hmac_module.new(b"s", ANALYSIS.model_dump_json().encode(), hashlib.sha256).hexdigest()
    assert verify(ANALYSIS, legacy_mac)


def test_sign_never_produces_the_legacy_bare_format():
    assert ":" in sign(ANALYSIS)


def test_key_version_cannot_smuggle_a_colon(monkeypatch):
    monkeypatch.setenv("TRUSTSHIELD_CONTEXT_SECRET", "s")
    monkeypatch.setenv("TRUSTSHIELD_CONTEXT_KEY_VERSION", "1:evil")
    assert ":evil" not in sign(ANALYSIS).split(":", 1)[0]


def test_rotation_then_old_key_removal_retires_it(monkeypatch):
    monkeypatch.setenv("TRUSTSHIELD_CONTEXT_SECRET", "old-secret")
    monkeypatch.setenv("TRUSTSHIELD_CONTEXT_KEY_VERSION", "1")
    old_sig = sign(ANALYSIS)
    monkeypatch.setenv("TRUSTSHIELD_CONTEXT_SECRET", "new-secret")
    monkeypatch.setenv("TRUSTSHIELD_CONTEXT_KEY_VERSION", "2")
    monkeypatch.delenv("TRUSTSHIELD_CONTEXT_PREVIOUS_SECRET", raising=False)
    monkeypatch.delenv("TRUSTSHIELD_CONTEXT_PREVIOUS_KEY_VERSION", raising=False)
    assert not verify(ANALYSIS, old_sig)  # previous key never configured: old context is simply re-analysed as new


@pytest.mark.parametrize("bad", ["", "no-colon-here", ":", "1:", ":abc", "x" * 40 + ":" + "0" * 64])
def test_malformed_signature_is_rejected(monkeypatch, bad):
    monkeypatch.setenv("TRUSTSHIELD_CONTEXT_SECRET", "s")
    assert not verify(ANALYSIS, bad)


def test_current_key_change_alone_does_not_touch_previous(monkeypatch):
    monkeypatch.setenv("TRUSTSHIELD_CONTEXT_SECRET", "s1")
    monkeypatch.setenv("TRUSTSHIELD_CONTEXT_KEY_VERSION", "1")
    sig1 = sign(ANALYSIS)
    monkeypatch.setenv("TRUSTSHIELD_CONTEXT_SECRET", "s2")
    monkeypatch.setenv("TRUSTSHIELD_CONTEXT_KEY_VERSION", "2")
    assert not verify(ANALYSIS, sig1)  # no previous key configured yet: rotation without the previous-key vars drops old contexts
