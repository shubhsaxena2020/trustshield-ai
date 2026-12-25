"""PDFs as people really send them: browser and Word exports use embedded fonts, scans have no text at all."""
import time
import zlib
from pathlib import Path

import pytest

from services.analysis.extractors.document_types import DocumentRejected
from services.analysis.extractors.pdf_text import extract_pdf
from services.analysis.pipeline import analyze_document

FIX = Path("tests/fixtures/uploads")


def _pdf(content: bytes, resources: bytes = b"<< /Font << /F1 4 0 R >> >>", filters: bytes = b"") -> bytes:
    """A structurally valid one-page PDF, with a cross-reference table."""
    objects = [
        b"<< /Type /Catalog /Pages 2 0 R >>",
        b"<< /Type /Pages /Kids [3 0 R] /Count 1 >>",
        b"<< /Type /Page /Parent 2 0 R /MediaBox [0 0 612 792] /Resources " + resources + b" /Contents 5 0 R >>",
        b"<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica >>",
        b"<< /Length " + str(len(content)).encode() + filters + b" >>\nstream\n" + content + b"\nendstream",
    ]
    out, offsets = bytearray(b"%PDF-1.4\n"), []
    for number, body in enumerate(objects, 1):
        offsets.append(len(out))
        out += str(number).encode() + b" 0 obj\n" + body + b"\nendobj\n"
    xref = len(out)
    out += b"xref\n0 6\n0000000000 65535 f \n" + b"".join(b"%010d 00000 n \n" % o for o in offsets)
    out += b"trailer\n<< /Size 6 /Root 1 0 R >>\nstartxref\n" + str(xref).encode() + b"\n%%EOF\n"
    return bytes(out)


def test_browser_exported_pdf_text_is_read():
    text = extract_pdf((FIX / "browser_print_scam.pdf").read_bytes()).text
    assert "Your SBI account is blocked".lower() in text.lower()
    assert "http://sbi-kyc-verify.xyz" in text


def test_scam_in_a_browser_exported_pdf_is_not_low_risk():
    result = analyze_document((FIX / "browser_print_scam.pdf").read_bytes(), "application/pdf", "notice.pdf")
    assert result.risk.score >= 60
    assert {"credential_request"} <= {e.category for e in result.evidence}


def test_ascii85_and_flate_filters_are_read():
    import base64
    body = base64.a85encode(zlib.compress(b"BT /F1 12 Tf 72 700 Td (Share the OTP now) Tj ET")) + b"~>"
    assert "Share the OTP now" in extract_pdf(_pdf(body, filters=b" /Filter [/ASCII85Decode /FlateDecode]")).text


@pytest.mark.parametrize("content", [b"", b"0 0 612 792 re f"])
def test_pdf_without_text_is_refused_instead_of_scored(content):
    with pytest.raises(DocumentRejected) as exc:
        analyze_document(_pdf(content), "application/pdf", "scan.pdf")
    assert (exc.value.status_code, exc.value.code) == (422, "unreadable_pdf")
    assert "screenshot" in exc.value.message


def test_undecodable_bytes_are_refused_instead_of_scored():
    noise = bytes(range(1, 32)) * 8
    with pytest.raises(DocumentRejected) as exc:
        extract_pdf(b"%PDF-1.4\n1 0 obj\n<< /Length 9 >>\nstream\n(" + noise + b")\nendstream\nendobj\n%%EOF\n")
    assert exc.value.code == "unreadable_pdf"


def test_hindi_text_counts_as_readable():
    from services.analysis.extractors.pdf_text import _is_readable
    assert _is_readable("आपका खाता बंद हो जाएगा, तुरंत KYC करें")
    assert not _is_readable("\x00\x01ab\x02\x03")
    assert not _is_readable(" \n ")


def test_bomb_inside_a_valid_pdf_is_rejected_quickly():
    start = time.monotonic()
    with pytest.raises(DocumentRejected):
        extract_pdf(_pdf(zlib.compress(b" " * (60 * 1024 * 1024)), filters=b" /Filter /FlateDecode"))
    assert time.monotonic() - start < 15


def test_very_long_page_stops_near_the_time_limit():
    start = time.monotonic()
    page = b"BT /F1 12 Tf " + b"(a) Tj " * 1_400_000 + b"ET"
    try:
        extract_pdf(_pdf(zlib.compress(page), filters=b" /Filter /FlateDecode"))
    except DocumentRejected:
        pass
    assert time.monotonic() - start < 20
