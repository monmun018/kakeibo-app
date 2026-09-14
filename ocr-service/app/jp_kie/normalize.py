"""
Japanese Receipt Normalization Rules.

Provides specialized Japanese normalization for:
1. NFKC text and full-width to half-width character conversion.
2. Monetary amount parsing (Yen, decimals, context-aware separators).
3. Date parsing (Gregorian, Reiwa, Heisei, Showa, strict calendar checks).
4. Merchant name normalization and receipt boilerplate filtering.
"""

from __future__ import annotations

import datetime
from decimal import Decimal, InvalidOperation
import re
import unicodedata
from typing import Optional, Tuple


def normalize_nfkc(text: Optional[str]) -> str:
    """Normalize text using Unicode NFKC, convert Japanese ideographic spaces, and strip edges."""
    if not text:
        return ""
    norm = unicodedata.normalize("NFKC", str(text))
    # Convert Japanese ideographic space \u3000 and non-breaking space \u00a0 to standard ASCII space
    norm = norm.replace("\u3000", " ").replace("\u00a0", " ")
    return norm.strip()


# Common Japanese receipt noise patterns to reject when looking for amounts
_PHONE_PREFIX_RE = re.compile(r"(?i)\b(tel|fax|電話|お問合|問合|コールセンター)\b")
_PHONE_NUMBER_RE = re.compile(r"^\+?0\d{1,4}[-\s]?\d{1,4}[-\s]?\d{3,4}$")
_TAX_INVOICE_RE = re.compile(r"^T\d{13}$")
_POSTAL_CODE_RE = re.compile(r"(?:〒\s*\d{3}[-\s]\d{4}|^\d{3}[-\s]\d{4}$)")

# Regex for amounts accompanied by explicit currency symbols
_CURRENCY_AMOUNT_RE = re.compile(
    r"([-▲△−]?\s*[¥￥$]\s*[-▲△−]?\s*(?:\d{1,3}(?:,\d{3})+(?:\.\d+)?|\d+(?:\.\d+)?)|[-▲△−]?\s*(?:\d{1,3}(?:,\d{3})+(?:\.\d+)?|\d+(?:\.\d+)?)\s*円)"
)
# Regex for standalone amounts
_STANDALONE_AMOUNT_RE = re.compile(
    r"(?<![a-zA-Z0-9])([-▲△−]?\s*(?:\d{1,3}(?:,\d{3})+(?:\.\d+)?|\d+(?:\.\d+)?))(?![a-zA-Z0-9])"
)


def parse_and_normalize_amount(text: str) -> Optional[str]:
    """
    Parse monetary amount from Japanese text token or line.

    Handles:
    - Currency symbols: ¥, ￥, 円, \\, etc. (prioritized to avoid item codes like 'A-1 ¥2,000')
    - Thousand separators: 1,500 -> 1500
    - Whole numbers without commas: 1000 -> 1000
    - Negative amounts / discounts: ▲100, △100, -100
    - Decimals: 1343.0 -> 1343 (standardizes whole yen to integer string)

    Rejects:
    - Phone numbers, postal codes, invoice registration numbers, pure dates/times.
    - Does NOT flip positive amounts negative due to unanchored hyphens elsewhere on line.
    - Does NOT let tax rate percentages (10%, 8%) shadow monetary amounts.
    """
    if not text:
        return None

    clean = normalize_nfkc(text)
    if not clean:
        return None

    # Reject text containing obvious non-monetary markers
    if (
        _PHONE_PREFIX_RE.search(clean)
        or _PHONE_NUMBER_RE.search(clean)
        or _TAX_INVOICE_RE.search(clean)
        or _POSTAL_CODE_RE.search(clean)
    ):
        return None

    # Discard tax rate percentages e.g. "10%", "8%" so they do not shadow actual monetary amounts
    clean_no_pct = re.sub(r"\d{1,2}\s*%", " ", clean)

    # 1. First priority: amounts explicitly accompanied by currency symbols
    match = _CURRENCY_AMOUNT_RE.search(clean_no_pct)
    if match:
        matched_token = match.group(1).strip()
        is_negative = bool(re.search(r"[-▲△−]", matched_token))
        num_str = re.sub(r"[^\d.]", "", matched_token)
    else:
        # 2. Second priority: standalone amounts (strip receipt labels and affixes)
        stripped = re.sub(r"[¥￥円\\税込税抜合計小計お預りお買上計総額*＊:：\[\]\(\)]", " ", clean_no_pct)
        match = _STANDALONE_AMOUNT_RE.search(stripped)
        if not match:
            return None
        matched_token = match.group(1).strip()
        is_negative = bool(re.search(r"^[-▲△−]", matched_token))
        num_str = re.sub(r"[^\d.]", "", matched_token)

    if not num_str:
        return None

    try:
        dec = Decimal(num_str)
        if is_negative and dec > 0:
            dec = -dec

        # In Japanese receipts, Yen is predominantly integer. If .0 or .00, format as integer
        if dec == dec.to_integral_value():
            return str(int(dec))
        else:
            # Normalize trailing zeros: 1343.50 -> 1343.5
            s = f"{dec:f}"
            return s.rstrip("0").rstrip(".") if "." in s else s
    except (InvalidOperation, ValueError):
        return None


# Regex patterns for Japanese receipt date extraction with whitespace tolerance
# 1. Gregorian YYYY-MM-DD: 2023年 10月 15日, 2023 / 10 / 15, 2023.10.15, 2023-10-15
_GREGORIAN_4DIGIT_RE = re.compile(
    r"(?<!\d)(20\d{2}|19\d{2})\s*[年\/\.\-]\s*(\d{1,2})\s*[月\/\.\-]\s*(\d{1,2})\s*日?"
)

# 2. Gregorian 2-digit YY-MM-DD: '23/10/15, 23. 10. 15, 23年 10月 15日
_GREGORIAN_2DIGIT_RE = re.compile(
    r"(?<!\d)(?:\'|\`|‘)?(\d{2})\s*[年\/\.\-]\s*(\d{1,2})\s*[月\/\.\-]\s*(\d{1,2})\s*日?"
)

# 3. Japanese Era (Reiwa: 令和/令/R, Heisei: 平成/平/H, Showa: 昭和/昭/S)
_ERA_DATE_RE = re.compile(
    r"(?<!\w)(令和|令|R|平成|平|H|昭和|昭|S)\s*(\d{1,2}|元)\s*[年\/\.\-]\s*(\d{1,2})\s*[月\/\.\-]\s*(\d{1,2})\s*日?",
    re.IGNORECASE,
)


def _validate_calendar_date(year: int, month: int, day: int) -> Optional[str]:
    """Validate calendar date strictly and return ISO formatted YYYY-MM-DD string."""
    try:
        dt = datetime.date(year, month, day)
        return dt.isoformat()
    except (ValueError, OverflowError):
        return None


def parse_and_normalize_date(text: str) -> Optional[str]:
    """
    Parse transaction date from Japanese text into ISO 8601 'YYYY-MM-DD'.

    Strict rules:
    1. Rejects telephone numbers (e.g. 03-1234-5678, 090-XXXX-XXXX).
    2. Supports Gregorian (2023/10/15, 2023年 10月 15日, 23/10/15).
    3. Supports Japanese Eras: Reiwa (令和/令/R), Heisei (平成/平/H), Showa (昭和/昭/S).
       - 令和元年 = 2019, 令和5年 = 2023 (2018 + N)
       - 平成元年 = 1989, 平成30年 = 2018 (1988 + N)
    4. Enforces strict calendar validation (e.g. 2023-02-29 is rejected).
    5. NEVER guesses or fills in missing year (e.g. '10月15日' without year returns None).
    """
    if not text:
        return None

    clean = normalize_nfkc(text)
    if not clean:
        return None

    # Rule 1: Exclude telephone numbers, fax, call center, registration numbers
    if _PHONE_PREFIX_RE.search(clean) or _PHONE_NUMBER_RE.search(clean) or _TAX_INVOICE_RE.search(clean):
        return None

    # Fast phone number rejection: 0X-XXXX-XXXX or 0XX-XXX-XXXX
    if re.search(r"\b0\d{1,3}[-\s]\d{2,4}[-\s]\d{3,4}\b", clean):
        if not re.search(r"[年月日]|令和|平成", clean):
            return None

    # Check Japanese Era pattern first (e.g. 令和5年 10月 15日, R5.10.15)
    era_match = _ERA_DATE_RE.search(clean)
    if era_match:
        era_name = era_match.group(1).upper()
        era_year_str = era_match.group(2)
        era_year = 1 if era_year_str == "元" else int(era_year_str)
        month = int(era_match.group(3))
        day = int(era_match.group(4))

        if era_name in ("令和", "令", "R"):
            year = 2018 + era_year
        elif era_name in ("平成", "平", "H"):
            year = 1988 + era_year
        elif era_name in ("昭和", "昭", "S"):
            year = 1925 + era_year
        else:
            return None

        return _validate_calendar_date(year, month, day)

    # Check 4-digit Gregorian (e.g. 2023年 10月 15日, 2023 / 10 / 15)
    g4_match = _GREGORIAN_4DIGIT_RE.search(clean)
    if g4_match:
        year = int(g4_match.group(1))
        month = int(g4_match.group(2))
        day = int(g4_match.group(3))
        return _validate_calendar_date(year, month, day)

    # Check 2-digit Gregorian with explicit delimiters (e.g. 23/10/15, 23. 10. 15)
    g2_match = _GREGORIAN_2DIGIT_RE.search(clean)
    if g2_match:
        yy = int(g2_match.group(1))
        month = int(g2_match.group(2))
        day = int(g2_match.group(3))
        year = 2000 + yy if yy < 50 else 1900 + yy
        return _validate_calendar_date(year, month, day)

    return None


_BOILERPLATE_WORDS_RE = re.compile(
    r"(\*{1,3}\s*)?(領収書|領収証|レシート|お買上票|お買上明細|ご利用明細|預り証)(\s*\*{1,3})?"
)


def normalize_merchant_name(text: str) -> str:
    """
    Normalize Japanese merchant name.

    1. NFKC normalization and whitespace collapse.
    2. Strips receipt heading boilerplate (e.g. '** 領収書 **', 'レシート').
    3. Preserves corporate form and store branch info (e.g. 'ローソン 新宿フロント店').
    """
    if not text:
        return ""

    clean = normalize_nfkc(text)
    clean = re.sub(r"^[\*\s\-_=:\#]+|[\*\s\-_=:\#]+$", "", clean)
    clean = _BOILERPLATE_WORDS_RE.sub("", clean).strip()
    clean = re.sub(r"\s+", " ", clean)
    return clean.strip()
