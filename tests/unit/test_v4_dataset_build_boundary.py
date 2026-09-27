"""The v4 dataset builder may read only whitelisted dev/public files, never spent or v2-reserved data."""
import importlib.util
from pathlib import Path

import pytest

ROOT = Path(__file__).resolve().parents[2]
spec = importlib.util.spec_from_file_location("v4_dataset_build", ROOT / "scripts" / "v4_dataset_build.py")
v4b = importlib.util.module_from_spec(spec)
spec.loader.exec_module(v4b)


@pytest.mark.parametrize("path", [
    "datasets/processed/trustshield-text-v1/test.jsonl",
    "datasets/holdout/trustshield-text-v2-holdout/holdout.jsonl",
    "datasets/raw/mendeley_financial_scams.jsonl",
    "datasets/raw/reportsmishing-Smishing-Dataset-IMC25.jsonl",
])
def test_refuses_spent_and_v2_reserved_paths(path):
    with pytest.raises(SystemExit) as exc:
        v4b.load(ROOT / path)
    assert exc.value.code == 3  # matches the module docstring's documented exit status


def test_allowed_inputs_are_exactly_the_dev_public_and_new_independent_files():
    names = {p.name for p in v4b.ALLOWED_INPUTS}
    assert names == {"train.jsonl", "validation.jsonl", "india_spam_sms.jsonl", "ucI_sms_spam.jsonl", "all.jsonl"}
    assert any("difraud_sms" in str(p) for p in v4b.ALLOWED_INPUTS)


def test_template_key_groups_otp_and_amount_variants():
    a = v4b.template_key("Your OTP is 123456")
    b = v4b.template_key("Your OTP is 987654")
    assert a == b
    assert v4b.template_key("Rs 5,000 credited to your account") == v4b.template_key("Rs 7,500 credited to your account")


def test_group_split_is_deterministic():
    assert v4b.group_hash("same key") == v4b.group_hash("same key")


def test_built_dataset_has_no_group_spanning_splits(tmp_path):
    out = ROOT / "datasets" / "processed" / "trustshield-text-v4-dev"
    if not out.exists():
        pytest.skip("v4 dev dataset not built in this environment")
    import json
    families_by_split = {}
    for split in ("train", "dev", "calibration"):
        fams = set()
        for line in (out / f"{split}.jsonl").read_text(encoding="utf-8").splitlines():
            if line.strip():
                fams.add(json.loads(line)["template_family"])
        families_by_split[split] = fams
    assert not (families_by_split["train"] & families_by_split["dev"])
    assert not (families_by_split["train"] & families_by_split["calibration"])
    assert not (families_by_split["dev"] & families_by_split["calibration"])


def test_template_key_collapses_punctuation_variants():
    # Punctuation-only variants collapse (the F5 fix). A separator-WORD difference ("is" vs ":") is a known remaining gap,
    # documented in docs/V4_SOURCE_SEARCH_FINDINGS.md -- this is a normalization rule, not an exhaustive similarity check.
    assert v4b.template_key("Urgent! Call now.") == v4b.template_key("Urgent call now")
    assert v4b.template_key("Your OTP: 987654") == v4b.template_key("Your OTP 987654")
