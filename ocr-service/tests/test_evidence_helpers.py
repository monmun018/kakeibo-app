"""Unit tests for receipt field evidence filtering and candidate ranking helpers."""

from app.evidence_helpers import (
    EvidenceLineInput,
    extract_valid_iso_date,
    is_date_noise_line,
    is_merchant_noise_line,
    rank_date_candidates,
    rank_merchant_candidates,
)


def _line(text: str, idx: int, ymin: int, ymax: int | None = None, score: float = 0.95) -> EvidenceLineInput:
    return EvidenceLineInput(
        text=text,
        box_1000=(ymin, 100, ymax if ymax is not None else ymin + 25, 900),
        score=score,
        page_number=1,
        line_index=idx,
    )


def test_extract_valid_iso_date_supports_spaced_jp_format_and_rejects_noise() -> None:
    assert extract_valid_iso_date("2026年 11月 25日 (水) 11:36TM") == "2026-11-25"
    assert extract_valid_iso_date("2026/11/5") == "2026-11-05"
    assert extract_valid_iso_date("レシートNo:0029-02-8031-00009922") is None
    assert extract_valid_iso_date("レシ-トNo:0000-00-0000-00000001") is None
    assert extract_valid_iso_date("TEL 042-729-3199") is None
    assert extract_valid_iso_date("登録番号:T1-0000-0000-0000") is None
    assert extract_valid_iso_date("登銀番号:T1-0000-0000-0000") is None
    assert extract_valid_iso_date("2026-02-30") is None


def test_timestamp_is_not_a_phone_number() -> None:
    assert extract_valid_iso_date("2026-11-25 11:36") == "2026-11-25"
    assert extract_valid_iso_date("2026-11-25 9:15") == "2026-11-25"
    assert is_date_noise_line("042 ー 729 ー 3199")


def test_contact_labels_are_distinct_from_merchant_names() -> None:
    assert not is_merchant_noise_line("WHITE LILY 駅前店")
    assert not is_merchant_noise_line("HOTEL SAKURA")
    assert is_merchant_noise_line("T E L：03-0123-4567")
    assert is_merchant_noise_line("FAX: 0312345678")


def test_part_time_ads_are_distinct_from_department_stores() -> None:
    assert is_merchant_noise_line("パートさん大歓迎")
    assert is_merchant_noise_line("パ ｰ ト：てすと")
    assert not is_merchant_noise_line("さくらデパート")


def test_totals_are_distinct_from_merchant_names() -> None:
    assert is_merchant_noise_line("合計 ¥1,280")
    assert not is_merchant_noise_line("TOTAL MARKET")


def test_rank_merchant_candidates_skips_header_noise_and_limits_to_five() -> None:
    entries = [
        _line("RR 領収書", 0, 80, 110),
        _line("領 収 書", 1, 115, 138),
        _line("ハサクラドラッグ", 2, 145, 200, score=0.96),
        _line("サクラドラッグ駅前店", 3, 275, 300, score=0.95),
        _line("登録番号:T1-0000-0000-0000", 4, 305, 325),
        _line("登銀番号:T1-0000-0000-0000", 5, 326, 345),
        _line("TEL.03-0123-4567", 6, 346, 365),
        _line("アルバイト募集中！", 7, 366, 385),
        _line("10:00~17:00", 8, 386, 405),
        _line("採用担当:たなかたろう", 9, 406, 425),
        _line("採用 担 当: てすと", 10, 426, 445),
        _line("レシ-トNo:0000-00-0000-00000001", 11, 446, 465),
        _line("2026年 11月 25日 (水) 11:36TM", 12, 466, 490),
        _line("さくら薬局", 13, 390, 415, score=0.80),
        _line("さくら薬局", 14, 416, 435, score=0.75),  # duplicate
    ]

    assert is_merchant_noise_line("RR 領収書") is True
    assert is_merchant_noise_line("登銀番号:T1-0000-0000-0000") is True
    assert is_merchant_noise_line("採用担当:たなかたろう") is True
    assert is_merchant_noise_line("採用 担 当: てすと") is True
    assert is_merchant_noise_line("レシ-トNo:0000-00-0000-00000001") is True
    assert is_merchant_noise_line("サクラドラッグ駅前店") is False

    ranked = rank_merchant_candidates(entries, max_candidates=5)
    texts = [e.text for e in ranked]
    assert "RR 領収書" not in texts
    assert "領 収 書" not in texts
    assert "TEL.03-0123-4567" not in texts
    assert "登録番号:T1-0000-0000-0000" not in texts
    assert "登銀番号:T1-0000-0000-0000" not in texts
    assert "採用担当:たなかたろう" not in texts
    assert "採用 担 当: てすと" not in texts
    assert "レシ-トNo:0000-00-0000-00000001" not in texts
    assert "アルバイト募集中！" not in texts
    assert texts[0] == "サクラドラッグ駅前店"
    assert "ハサクラドラッグ" in texts
    assert texts.count("さくら薬局") == 1
    assert len(ranked) <= 5


def test_rank_date_candidates_prioritizes_purchase_date_over_return_deadline() -> None:
    entries = [
        _line("返品期限 2026/12/02 まで", 1, 100),
        _line("レシートNo:0029-02-8031-00009922", 2, 140),
        _line("2026年 11月 25日 (水) 18:42", 3, 180),
        _line("2026/11/25", 4, 210),  # duplicate date
    ]

    ranked = rank_date_candidates(entries, max_candidates=3)
    assert [(iso, e.text) for iso, e in ranked] == [
        ("2026-11-25", "2026年 11月 25日 (水) 18:42"),
        ("2026-12-02", "返品期限 2026/12/02 まで"),
    ]
