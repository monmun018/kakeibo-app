import pytest
from app.main import normalize_ocr_output, cluster_lines_by_y


def test_cluster_lines_by_y_solves_zigzag_totals():
    """
    Test receipt items where right-column prices have slightly lower ymin
    than left-column labels (the exact cause of bug where 合計 was associated with ￥5.000).
    """
    entries = [
        {
            "text": "合計",
            "score": 0.99,
            "xmin": 122.0,
            "ymin": 717.0,
            "xmax": 174.0,
            "ymax": 753.0,
        },
        {
            "text": "￥2,650",
            "score": 0.86,
            "xmin": 335.0,
            "ymin": 715.0,
            "xmax": 490.0,
            "ymax": 747.0,
        },
        {
            "text": "現金",
            "score": 0.93,
            "xmin": 120.0,
            "ymin": 745.0,
            "xmax": 174.0,
            "ymax": 779.0,
        },
        {
            "text": "￥5,000",
            "score": 0.91,
            "xmin": 409.0,
            "ymin": 741.0,
            "xmax": 490.0,
            "ymax": 771.0,
        },
        {
            "text": "お釣",
            "score": 0.94,
            "xmin": 123.0,
            "ymin": 773.0,
            "xmax": 176.0,
            "ymax": 804.0,
        },
        {
            "text": "￥2,350",
            "score": 0.90,
            "xmin": 407.0,
            "ymin": 762.0,
            "xmax": 488.0,
            "ymax": 795.0,
        },
    ]

    lines, scores = cluster_lines_by_y(entries)

    assert lines == [
        "合計 ￥2,650",
        "現金 ￥5,000",
        "お釣 ￥2,350",
    ]
    assert len(scores) == 3
    assert all(0.85 <= s <= 1.0 for s in scores)


def test_cluster_lines_multi_items_same_line():
    """Test three items on a single line sorted from left to right."""
    entries = [
        # Right item
        {
            "text": "￥241",
            "score": 0.93,
            "xmin": 431.0,
            "ymin": 689.0,
            "xmax": 490.0,
            "ymax": 719.0,
        },
        # Left item
        {
            "text": "内税",
            "score": 0.98,
            "xmin": 124.0,
            "ymin": 691.0,
            "xmax": 175.0,
            "ymax": 723.0,
        },
        # Middle item
        {
            "text": "10%",
            "score": 0.93,
            "xmin": 272.0,
            "ymin": 689.0,
            "xmax": 313.0,
            "ymax": 722.0,
        },
    ]

    lines, scores = cluster_lines_by_y(entries)
    assert lines == ["内税 10% ￥241"]


def test_normalize_ocr_output_with_paddlex_result():
    """Test normalize_ocr_output with dict-style OCR result containing dt_polys/rec_boxes."""
    raw_result = [
        {
            "rec_texts": ["週末ラチ豚肩", "￥1.400", "合計", "￥2.650"],
            "rec_scores": [0.85, 0.90, 0.99, 0.86],
            "rec_boxes": [
                [129.0, 559.0, 287.0, 587.0],
                [384.0, 560.0, 464.0, 585.0],
                [122.0, 717.0, 174.0, 753.0],
                [335.0, 715.0, 490.0, 747.0],
            ],
        }
    ]

    lines, scores = normalize_ocr_output(raw_result)
    assert lines == [
        "週末ラチ豚肩 ￥1.400",
        "合計 ￥2.650",
    ]


def test_normalize_ocr_output_with_standard_ppocr_list():
    """Test normalize_ocr_output with standard engine.ocr() list format."""
    raw_result = [
        [
            [[[129, 559], [287, 559], [287, 587], [129, 587]], ("週末ラチ豚肩", 0.85)],
            [[[384, 560], [464, 560], [464, 585], [384, 585]], ("￥1.400", 0.90)],
            [[[122, 717], [174, 717], [174, 753], [122, 753]], ("合計", 0.99)],
            [[[335, 715], [490, 715], [490, 747], [335, 747]], ("￥2.650", 0.86)],
        ]
    ]

    lines, scores = normalize_ocr_output(raw_result)
    assert lines == [
        "週末ラチ豚肩 ￥1.400",
        "合計 ￥2.650",
    ]


def test_cluster_lines_empty_and_single_entry():
    """Test empty input and single entry handling."""
    assert cluster_lines_by_y([]) == ([], [])

    single_entry = [{
        "text": "Only Line",
        "score": None,
        "xmin": 10.0,
        "ymin": 20.0,
        "xmax": 100.0,
        "ymax": 40.0,
    }]
    lines, scores = cluster_lines_by_y(single_entry)
    assert lines == ["Only Line"]
    assert scores == []

