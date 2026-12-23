"""Unit tests for receipt field evidence filtering and candidate ranking helpers."""

from app.evidence_helpers import (
    EvidenceLineInput,
    extract_valid_iso_date,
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
    assert extract_valid_iso_date("TEL 042-729-3199") is None
    assert extract_valid_iso_date("登録番号:T1-0000-0000-0000") is None
    assert extract_valid_iso_date("2026-02-30") is None


def test_rank_merchant_candidates_skips_header_noise_and_limits_to_five() -> None:
    entries = [
        _line("RR 領収書", 0, 80, 110),
        _line("領 収 書", 1, 115, 138),
        _line("サクラドラッグ", 2, 145, 200, score=0.96),
        _line("サクラドラッグ駅前店", 3, 210, 235, score=0.95),
        _line("登録番号:T1-0000-0000-0000", 4, 240, 260),
        _line("TEL.03-0123-4567", 5, 265, 285),
        _line("アルバイト募集中！", 6, 300, 320),
        _line("10:00~17:00", 7, 325, 345),
        _line("2026年 11月 25日 (水) 11:36TM", 8, 355, 380),
        _line("さくら薬局", 9, 390, 415, score=0.80),
        _line("さくら薬局", 10, 416, 435, score=0.75),  # duplicate
    ]

    assert is_merchant_noise_line("RR 領収書") is True
    assert is_merchant_noise_line("サクラドラッグ駅前店") is False

    ranked = rank_merchant_candidates(entries, max_candidates=5)
    texts = [e.text for e in ranked]
    assert "RR 領収書" not in texts
    assert "領 収 書" not in texts
    assert "TEL.03-0123-4567" not in texts
    assert "登録番号:T1-0000-0000-0000" not in texts
    assert "アルバイト募集中！" not in texts
    assert texts[0] == "サクラドラッグ駅前店"
    assert "サクラドラッグ" in texts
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
