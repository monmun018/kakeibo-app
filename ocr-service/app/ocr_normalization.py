"""Shared OCR normalization and Y-axis line clustering module.

Provides unified prediction extraction and line clustering across both /ocr/image and /process.
"""

from typing import Any, List, Optional, Tuple


class LineCluster:
    """Represents a horizontal text line cluster aggregating one or more bounding boxes on a single page."""

    def __init__(self, first_box: dict[str, Any]) -> None:
        self.boxes: list[dict[str, Any]] = [first_box]
        self.page_number: int = int(first_box.get("page_number", 1))
        self.ymin: float = float(first_box["ymin"])
        self.ymax: float = float(first_box["ymax"])
        self.xmin: float = float(first_box["xmin"])
        self.xmax: float = float(first_box["xmax"])
        self.center_y: float = float(first_box["center_y"])
        self.avg_height: float = float(first_box["height"])

    def can_add(self, box: dict[str, Any]) -> tuple[bool, float]:
        """Determine if a bounding box belongs to this line cluster."""
        # Never cluster across different pages
        if int(box.get("page_number", 1)) != self.page_number:
            return False, 0.0

        box_ymin = float(box["ymin"])
        box_ymax = float(box["ymax"])
        box_xmin = float(box["xmin"])
        box_xmax = float(box["xmax"])
        box_height = float(box["height"])
        box_width = float(box["width"])
        box_center_y = float(box["center_y"])

        # Vertical overlap calculation
        overlap = max(0.0, min(self.ymax, box_ymax) - max(self.ymin, box_ymin))
        min_height = min(self.avg_height, box_height)
        overlap_ratio = overlap / min_height if min_height > 0 else 0.0
        center_distance = abs(self.center_y - box_center_y)

        # Must satisfy minimum vertical overlap (>= 40%) or close center alignment
        min_overlap_ratio_threshold = 0.40
        max_center_distance_factor = 0.55
        if (
            overlap_ratio < min_overlap_ratio_threshold
            and center_distance > max_center_distance_factor * min_height
        ):
            return False, 0.0

        # Horizontal collision check: boxes in the same line cannot overlap significantly horizontally
        max_horizontal_overlap_ratio = 0.25
        for existing in self.boxes:
            h_overlap = max(0.0, min(existing["xmax"], box_xmax) - max(existing["xmin"], box_xmin))
            h_min_width = min(existing["width"], box_width)
            if h_min_width > 0 and (h_overlap / h_min_width) > max_horizontal_overlap_ratio:
                return False, 0.0

        # Higher vertical overlap and closer centers produce higher matching score
        match_score = overlap_ratio - (center_distance / min_height) * 0.2
        return True, match_score

    def add(self, box: dict[str, Any]) -> None:
        """Append a box and update cluster vertical bounds and running averages."""
        self.boxes.append(box)
        self.ymin = min(self.ymin, float(box["ymin"]))
        self.ymax = max(self.ymax, float(box["ymax"]))
        self.xmin = min(self.xmin, float(box["xmin"]))
        self.xmax = max(self.xmax, float(box["xmax"]))
        box_count = len(self.boxes)
        self.center_y = sum(float(b["center_y"]) for b in self.boxes) / box_count
        self.avg_height = sum(float(b["height"]) for b in self.boxes) / box_count


def _extract_coords(box: Any) -> Optional[Tuple[float, float, float, float]]:
    """Extract (xmin, ymin, xmax, ymax) from various box representation formats."""
    if box is None:
        return None
    try:
        points = box.tolist() if hasattr(box, "tolist") else box
        if not isinstance(points, (list, tuple)) or not points:
            return None
        if isinstance(points[0], (list, tuple)):
            xs = [float(point[0]) for point in points if len(point) >= 2]
            ys = [float(point[1]) for point in points if len(point) >= 2]
            if xs and ys:
                return min(xs), min(ys), max(xs), max(ys)
        elif len(points) >= 4:
            x1, y1, x2, y2 = float(points[0]), float(points[1]), float(points[2]), float(points[3])
            return min(x1, x2), min(y1, y2), max(x1, x2), max(y1, y2)
    except Exception:
        pass
    return None


def _coerce_page_number(value: Any, default_page: int) -> int:
    """Convert optional Paddle page metadata to a stable positive page number."""
    if value is None:
        return int(default_page)
    try:
        return int(value)
    except (TypeError, ValueError):
        return int(default_page)


def normalize_prediction_entries(raw_result: Any, default_page: int = 1) -> list[dict[str, Any]]:
    """Extract individual text boxes with coordinates and confidence scores from raw OCR results.

    Supports:
    - Single dict or list of dicts (PaddleX style with rec_texts, rec_scores, rec_boxes/dt_polys)
    - Single object or list of objects with attributes
    - Legacy PaddleOCR list format [[box, (text, score)], ...]
    """
    if raw_result is None:
        return []

    # If a single dict or object is passed, wrap in a list
    if isinstance(raw_result, dict) or hasattr(raw_result, "rec_texts"):
        items = [raw_result]
    elif isinstance(raw_result, (list, tuple)):
        items = list(raw_result)
    else:
        return []

    entries: list[dict[str, Any]] = []

    def process_item(item: Any, page_num: int) -> None:
        if item is None:
            return

        # Case 1: Dict format (PaddleX OCRResult or dict)
        if isinstance(item, dict):
            texts = item.get("rec_texts")
            scores = item.get("rec_scores")
            boxes = item.get("rec_boxes")
            if boxes is None:
                boxes = item.get("dt_polys")

            page_value = item.get("page_number")
            if page_value is None:
                page_value = item.get("page_index")
            item_page = _coerce_page_number(page_value, page_num)

            if isinstance(texts, list):
                for index, text in enumerate(texts):
                    if not isinstance(text, str):
                        continue
                    normalized = text.strip()
                    if not normalized:
                        continue

                    score = None
                    if isinstance(scores, list) and index < len(scores):
                        try:
                            score = float(scores[index])
                        except (TypeError, ValueError):
                            score = None

                    coords = None
                    if hasattr(boxes, "__len__") and index < len(boxes):
                        coords = _extract_coords(boxes[index])

                    if coords:
                        xmin, ymin, xmax, ymax = coords
                    else:
                        xmin = 0.0
                        ymin = float(index * 20)
                        xmax = 100.0
                        ymax = float(index * 20 + 15)

                    width = max(1.0, xmax - xmin)
                    height = max(1.0, ymax - ymin)
                    center_y = (ymin + ymax) / 2.0

                    entries.append({
                        "text": normalized,
                        "score": score,
                        "xmin": xmin,
                        "ymin": ymin,
                        "xmax": xmax,
                        "ymax": ymax,
                        "width": width,
                        "height": height,
                        "center_y": center_y,
                        "page_number": item_page,
                        # Keep source geometry separate from fallback coordinates used only for
                        # line clustering. A missing detector box must never become evidence.
                        "source_box": coords,
                        "has_source_box": coords is not None,
                    })
                return

        # Case 2: Object with attributes (e.g. PaddleX OCRResult instance)
        if hasattr(item, "rec_texts"):
            texts = getattr(item, "rec_texts", []) or []
            scores = getattr(item, "rec_scores", []) or []
            boxes = getattr(item, "rec_boxes", None)
            if boxes is None:
                boxes = getattr(item, "dt_polys", None)
            page_value = getattr(item, "page_number", None)
            if page_value is None:
                page_value = getattr(item, "page_index", None)
            item_page = _coerce_page_number(page_value, page_num)

            for index, text in enumerate(texts):
                if not isinstance(text, str):
                    continue
                normalized = text.strip()
                if not normalized:
                    continue

                score = None
                if isinstance(scores, list) and index < len(scores):
                    try:
                        score = float(scores[index])
                    except (TypeError, ValueError):
                        score = None

                coords = None
                if hasattr(boxes, "__len__") and index < len(boxes):
                    coords = _extract_coords(boxes[index])

                if coords:
                    xmin, ymin, xmax, ymax = coords
                else:
                    xmin = 0.0
                    ymin = float(index * 20)
                    xmax = 100.0
                    ymax = float(index * 20 + 15)

                width = max(1.0, xmax - xmin)
                height = max(1.0, ymax - ymin)
                center_y = (ymin + ymax) / 2.0

                entries.append({
                    "text": normalized,
                    "score": score,
                    "xmin": xmin,
                    "ymin": ymin,
                    "xmax": xmax,
                    "ymax": ymax,
                    "width": width,
                    "height": height,
                    "center_y": center_y,
                    "page_number": item_page,
                    "source_box": coords,
                    "has_source_box": coords is not None,
                })
            return

        # Case 3: Legacy PaddleOCR format [[box, (text, score)], ...]
        if isinstance(item, (list, tuple)):
            # If item is [[box, (text, score)]], i.e. nested list representing lines
            if (len(item) == 2 and isinstance(item[1], (list, tuple))
                    and len(item[1]) >= 1 and isinstance(item[1][0], str)):
                coords = _extract_coords(item[0])
                text = str(item[1][0]).strip()
                if not text:
                    return
                score = None
                if len(item[1]) > 1:
                    try:
                        score = float(item[1][1])
                    except (TypeError, ValueError):
                        score = None

                if coords:
                    xmin, ymin, xmax, ymax = coords
                else:
                    xmin, ymin, xmax, ymax = 0.0, 0.0, 100.0, 20.0

                width = max(1.0, xmax - xmin)
                height = max(1.0, ymax - ymin)
                center_y = (ymin + ymax) / 2.0

                entries.append({
                    "text": text,
                    "score": score,
                    "xmin": xmin,
                    "ymin": ymin,
                    "xmax": xmax,
                    "ymax": ymax,
                    "width": width,
                    "height": height,
                    "center_y": center_y,
                    "page_number": page_num,
                    "source_box": coords,
                    "has_source_box": coords is not None,
                })
                return

            # Otherwise, unroll list elements (e.g. list of lines or list of pages)
            for sub_index, sub_item in enumerate(item):
                process_item(sub_item, page_num)

    for idx, element in enumerate(items):
        process_item(element, default_page)

    return entries


def cluster_lines_with_details(
    entries: list[dict[str, Any]],
) -> tuple[list[str], list[float], list[dict[str, Any]]]:
    """Cluster OCR bounding boxes into horizontal lines grouped by Y overlap and horizontal order.

    Returns:
    - clustered_lines: list of formatted string lines
    - confidence_scores: list of average confidence score per line
    - line_details: list of detailed cluster dicts containing box coordinates and constituent boxes
    """
    if not entries:
        return [], [], []

    # Step 1: Filter and normalize coordinate inputs
    valid_entries: list[dict[str, Any]] = []
    for entry in entries:
        text = str(entry.get("text", "")).strip()
        if not text:
            continue

        xmin = float(entry.get("xmin", 0.0))
        ymin = float(entry.get("ymin", 0.0))
        xmax = float(entry.get("xmax", xmin + 1.0))
        ymax = float(entry.get("ymax", ymin + 1.0))
        if xmax < xmin:
            xmin, xmax = xmax, xmin
        if ymax < ymin:
            ymin, ymax = ymax, ymin

        width = max(1.0, xmax - xmin)
        height = max(1.0, ymax - ymin)
        center_y = (ymin + ymax) / 2.0

        score = entry.get("score")
        if score is not None:
            try:
                score = float(score)
            except (TypeError, ValueError):
                score = None

        page_number = int(entry.get("page_number", 1))

        valid_entries.append({
            "text": text,
            "score": score,
            "xmin": xmin,
            "ymin": ymin,
            "xmax": xmax,
            "ymax": ymax,
            "width": width,
            "height": height,
            "center_y": center_y,
            "page_number": page_number,
            "source_box": entry.get("source_box"),
            "has_source_box": bool(
                entry.get("has_source_box", entry.get("source_box") is not None)
            ),
        })

    if not valid_entries:
        return [], [], []

    # Step 2: Sort entries by page_number, then center_y, then xmin
    sorted_entries = sorted(
        valid_entries,
        key=lambda item: (item["page_number"], item["center_y"], item["xmin"]),
    )

    # Step 3: Cluster bounding boxes
    clusters: list[LineCluster] = []
    for box in sorted_entries:
        best_cluster: Optional[LineCluster] = None
        best_score = -1.0
        for cluster in clusters:
            can_merge, score = cluster.can_add(box)
            if can_merge and score > best_score:
                best_score = score
                best_cluster = cluster

        if best_cluster is not None:
            best_cluster.add(box)
        else:
            clusters.append(LineCluster(box))

    # Step 4: Sort clusters by page_number, then center_y
    clusters.sort(key=lambda c: (c.page_number, c.center_y))

    clustered_lines: list[str] = []
    confidence_scores: list[float] = []
    line_details: list[dict[str, Any]] = []

    # Step 5: Format each cluster into a single text line sorted left-to-right
    for cluster in clusters:
        cluster.boxes.sort(key=lambda b: b["xmin"])
        line_text = " ".join(b["text"] for b in cluster.boxes).strip()
        if line_text:
            clustered_lines.append(line_text)
            box_scores = [b["score"] for b in cluster.boxes if b["score"] is not None]
            avg_score = sum(box_scores) / len(box_scores) if box_scores else None
            if avg_score is not None:
                confidence_scores.append(avg_score)

            source_boxes = [b.get("source_box") for b in cluster.boxes]
            has_source_box = all(
                b.get("has_source_box", b.get("source_box") is not None)
                and b.get("source_box") is not None
                for b in cluster.boxes
            )
            line_details.append({
                "text": line_text,
                "score": avg_score,
                "page_number": cluster.page_number,
                "box": [cluster.ymin, cluster.xmin, cluster.ymax, cluster.xmax],
                "source_box": (
                    [
                        min(float(box[1]) for box in source_boxes),
                        min(float(box[0]) for box in source_boxes),
                        max(float(box[3]) for box in source_boxes),
                        max(float(box[2]) for box in source_boxes),
                    ]
                    if has_source_box
                    else None
                ),
                "has_source_box": has_source_box,
                "constituent_boxes": cluster.boxes,
            })

    return clustered_lines, confidence_scores, line_details


def cluster_lines_by_y(entries: list[dict[str, Any]]) -> tuple[list[str], list[float]]:
    """Cluster OCR bounding boxes into horizontal lines, returning (lines, scores)."""
    lines, scores, _ = cluster_lines_with_details(entries)
    return lines, scores


def normalize_ocr_output(raw_result: Any, default_page: int = 1) -> tuple[list[str], list[float]]:
    """Normalize raw OCR engine output into formatted text lines and confidence scores.

    Applies Y-axis line clustering when bounding box coordinates are available,
    falling back to recursive traversal when coordinate metadata is missing.
    """
    prediction_entries = normalize_prediction_entries(raw_result, default_page=default_page)
    if prediction_entries:
        lines, scores = cluster_lines_by_y(prediction_entries)
        if lines:
            return lines, scores

    text_lines: list[str] = []
    confidence_values: list[float] = []

    def append_text(text: Any, score: Any) -> None:
        if not isinstance(text, str):
            return
        normalized = text.strip()
        if not normalized:
            return
        text_lines.append(normalized)
        if isinstance(score, (float, int)):
            confidence_values.append(float(score))

    def walk(node: Any) -> None:
        if node is None:
            return
        if hasattr(node, "rec_texts"):
            texts = getattr(node, "rec_texts", []) or []
            scores = getattr(node, "rec_scores", []) or []
            for index, text in enumerate(texts):
                score = scores[index] if index < len(scores) else None
                append_text(text, score)
            return
        if isinstance(node, dict):
            if isinstance(node.get("rec_texts"), list):
                texts = node.get("rec_texts") or []
                scores = node.get("rec_scores") or []
                for index, text in enumerate(texts):
                    score = scores[index] if index < len(scores) else None
                    append_text(text, score)
                return
            for value in node.values():
                walk(value)
            return
        if isinstance(node, (list, tuple)):
            if len(node) == 2 and isinstance(node[1], (list, tuple)) and len(node[1]) >= 1:
                text = node[1][0]
                score = node[1][1] if len(node[1]) > 1 else None
                append_text(text, score)
                return
            for value in node:
                walk(value)

    walk(raw_result)
    return text_lines, confidence_values
