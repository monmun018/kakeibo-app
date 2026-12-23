"""Shared noise filtering, date validation, and candidate ranking for receipt field evidence."""

from __future__ import annotations

from dataclasses import dataclass
from datetime import date
import re
from typing import Iterable, Sequence
import unicodedata


@dataclass(frozen=True)
class EvidenceLineInput:
    """Normalized OCR line entry used for candidate ranking."""

    text: str
    box_1000: tuple[int, int, int, int]
    score: float | None
    page_number: int
    line_index: int


_DASH_VARIANTS_RE = re.compile(r"[‐‑‒–—−ーｰ]")

# Preserve boundaries between merchant words and between a date and its time.
_CONTACT_NOISE_RE = re.compile(
    r"(?<![a-z])(?:t\s*e\s*l|f\s*a\s*x)(?![a-z])|"
    r"\b\d{3,}\s*-\s*\d{2,4}\s*-\s*\d{3,}\b",
    re.IGNORECASE,
)

_DATE_NOISE_RE = re.compile(
    r"(レシート\s*no|レシ-ト\s*no|伝票\s*no|\bno\s*[:：.]?\s*\d|登録番号|番号|"
    r"t\d{1,2}-?\d{4}-?\d{4}-?\d{4}|\bt\d{13}\b|"
    r"電話|会員|カード番号|端末|承認番号|口座|郵便)",
    re.IGNORECASE,
)

_NON_PURCHASE_DATE_RE = re.compile(
    r"(期限|有効|返品|交換|キャンペーン|応募|発行|印字|賞味|消費)"
)

_DATE_RE = re.compile(
    r"(?<!\d)(20\d{2})\s*[-/.年]\s*(\d{1,2})\s*[-/.月]\s*(\d{1,2})\s*日?(?!\d)"
)

_MERCHANT_TITLE_NOISE_RE = re.compile(
    r"^(?:[A-Za-z0-9]{1,3}\s+)?(領収書|領収証|レシート|お買い上げ|御買上|明細書|お客様控え|店舗控え|売上票|クレジット控え|控)$"
)

_MERCHANT_META_NOISE_RE = re.compile(
    r"^(?:合計|小計|total|amount|tổng):?[¥$₫]?\d|"
    r"(登録番号|番号|t\d{1,2}-?\d{4}-?\d{4}-?\d{4}|\bt\d{13}\b|"
    r"レシ-ト|レシート\s*no|伝票\s*no|\bno\s*[:：.]?\s*[\d-]|"
    r"採用|担当|擔当|担當|擔當|スタッフ|アルバイト|"
    r"^パ-ト$|パ-ト(?:さん|タイム|急募|歓迎|従業員|:)|募集|時給|シフト|"
    r"電話|〒|https?://|www\.|"
    r"レジ|営業時間|定休日|ご利用ありがとう|毎度ありがとう|"
    r"ありがとうございます|お問い合わせ|お電話|ポイント|会員|口座|承認番号|取扱)",
    re.IGNORECASE,
)

_TIME_RANGE_RE = re.compile(r"\d{1,2}:\d{2}\s*[~〜～\-]\s*\d{1,2}:\d{2}")
_PURE_SYMBOL_OR_NUM_RE = re.compile(r"^[\d\s,.\-+*/¥￥$₫():：#%・=]+$")

_STORE_SUFFIX_RE = re.compile(
    r"(店|薬局|ドラッグ|マート|ストア|スーパー|カフェ|珈琲|食堂|百貨店|市場|コンビニ|"
    r"クリニック|病院|ベーカリー|パン|キッチン|酒場|書店|電気|電機|ホーム|"
    r"mart|store|cafe|coffee|bakery|pharmacy|super)",
    re.IGNORECASE,
)
_BRANCH_SUFFIX_RE = re.compile(r"(?:支店|本店|駅前店|店)$")


def _normalize(text: str) -> str:
    return unicodedata.normalize("NFKC", text or "").strip()


def _normalize_dashes(text: str) -> str:
    return _DASH_VARIANTS_RE.sub("-", text)


def _dedupe_key(text: str) -> str:
    return re.sub(r"[\s　]+", "", _normalize(text)).lower()


def is_date_noise_line(text: str) -> bool:
    """Return True when a line looks like a receipt number, phone, or registration ID."""
    norm = _normalize(text)
    if not norm:
        return True
    dash_norm = _normalize_dashes(norm)
    dash_compact = re.sub(r"[\s　]+", "", dash_norm)
    return bool(
        _CONTACT_NOISE_RE.search(dash_norm)
        or _DATE_NOISE_RE.search(dash_norm)
        or _DATE_NOISE_RE.search(dash_compact)
    )


def is_non_purchase_date_line(text: str) -> bool:
    """Return True when a line refers to return/expiry/campaign dates rather than purchase date."""
    return bool(_NON_PURCHASE_DATE_RE.search(_normalize(text)))


def extract_valid_iso_date(text: str) -> str | None:
    """Extract a validated YYYY-MM-DD date from text, rejecting receipt IDs and phone numbers."""
    norm = _normalize(text)
    if not norm or is_date_noise_line(norm):
        return None
    for match in _DATE_RE.finditer(norm):
        year = int(match.group(1))
        month = int(match.group(2))
        day = int(match.group(3))
        if not (2000 <= year <= 2100):
            continue
        try:
            parsed = date(year, month, day)
        except ValueError:
            continue
        return parsed.isoformat()
    return None


def is_merchant_noise_line(text: str) -> bool:
    """Return True when an OCR header line should not be suggested as a merchant name."""
    norm = _normalize(text)
    compact = re.sub(r"[\s　]+", "", norm)
    if len(compact) < 2:
        return True
    if _PURE_SYMBOL_OR_NUM_RE.match(norm):
        return True
    if _MERCHANT_TITLE_NOISE_RE.match(norm) or _MERCHANT_TITLE_NOISE_RE.match(compact):
        return True
    dash_norm = _normalize_dashes(norm)
    dash_compact = re.sub(r"[\s　]+", "", dash_norm)
    if (
        _CONTACT_NOISE_RE.search(dash_norm)
        or _MERCHANT_META_NOISE_RE.search(dash_norm)
        or _MERCHANT_META_NOISE_RE.search(dash_compact)
    ):
        return True
    if _TIME_RANGE_RE.search(dash_norm):
        return True
    if extract_valid_iso_date(norm) is not None:
        return True
    return False


def score_merchant_line(entry: EvidenceLineInput) -> int:
    """Score a candidate merchant line (higher is better)."""
    norm = _normalize(entry.text)
    compact = re.sub(r"[\s　]+", "", norm)
    ymin, _, ymax, _ = entry.box_1000
    height = max(0, ymax - ymin)

    score = 0
    if _STORE_SUFFIX_RE.search(norm):
        score += 50
    if _BRANCH_SUFFIX_RE.search(compact):
        score += 35
    if height >= 35:
        score += 20
    if ymin <= 300:
        score += 15
    elif ymin <= 380:
        score += 8
    if entry.line_index <= 4:
        score += 12
    elif entry.line_index <= 8:
        score += 5
    # Slight preference for concise store names (3..28 chars) over long slogans/addresses.
    if 3 <= len(compact) <= 28:
        score += 10
    elif len(compact) > 40:
        score -= 15
    if entry.score is not None:
        score += int(round(entry.score * 10))
    return score


def rank_merchant_candidates(
    entries: Iterable[EvidenceLineInput],
    max_candidates: int = 5,
) -> list[EvidenceLineInput]:
    """Return up to max_candidates deduplicated, noise-filtered merchant lines ordered best-first."""
    scored: list[tuple[int, int, EvidenceLineInput]] = []
    for entry in entries:
        ymin = entry.box_1000[0]
        if entry.line_index >= 12 and ymin > 450:
            continue
        if is_merchant_noise_line(entry.text):
            continue
        scored.append((score_merchant_line(entry), -entry.line_index, entry))

    scored.sort(key=lambda item: (item[0], item[1]), reverse=True)
    result: list[EvidenceLineInput] = []
    seen: set[str] = set()
    for _, _, entry in scored:
        key = _dedupe_key(entry.text)
        if not key or key in seen:
            continue
        seen.add(key)
        result.append(entry)
        if len(result) >= max_candidates:
            break
    return result


def rank_date_candidates(
    entries: Sequence[EvidenceLineInput],
    max_candidates: int = 3,
) -> list[tuple[str, EvidenceLineInput]]:
    """Return valid (iso_date, entry) candidates ordered with purchase dates before deadlines."""
    purchase: list[tuple[str, EvidenceLineInput]] = []
    secondary: list[tuple[str, EvidenceLineInput]] = []
    for entry in entries:
        iso_date = extract_valid_iso_date(entry.text)
        if not iso_date:
            continue
        if is_non_purchase_date_line(entry.text):
            secondary.append((iso_date, entry))
        else:
            purchase.append((iso_date, entry))

    ordered = purchase + secondary
    deduped: list[tuple[str, EvidenceLineInput]] = []
    seen: set[str] = set()
    for iso_date, entry in ordered:
        if iso_date in seen:
            continue
        seen.add(iso_date)
        deduped.append((iso_date, entry))
        if len(deduped) >= max_candidates:
            break
    return deduped
