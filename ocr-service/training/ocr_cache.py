"""
OCR Result Caching Infrastructure for Japanese Receipt Processing (Task 3).

Stores raw OCR polygon detections, confidences, and geometric layouts indexed by
image hash, engine configuration, and preprocessing parameters.

Invariants:
1. Missing confidence is preserved as None; NEVER fabricated as 1.0.
2. Geometry preserves pixel coordinates and normalized polygon IDs.
3. Cache serialization format is robust JSON Lines (JSONL) with atomic write.
4. Compound indexing by (image_sha256, ocr_engine, preprocessing_version) prevents stale cache across engine revisions.
5. Decouples heavy OCR inference (accelerated via GPU on mun-pc) from fast ranker experimentation.
"""

from __future__ import annotations

import dataclasses
import hashlib
import json
import logging
import os
from pathlib import Path
import tempfile
import time
from typing import Any, Dict, List, Optional, Tuple

logger = logging.getLogger(__name__)


@dataclasses.dataclass
class OcrCacheEntry:
    """Individual cached OCR extraction result for a receipt image."""
    image_id: str
    image_sha256: str
    ocr_engine: str
    model_names: List[str]
    device: str
    polygons: List[Dict[str, Any]]
    raw_text: str
    latency_ms: float
    preprocessing_version: str = "v1"

    def to_dict(self) -> Dict[str, Any]:
        return dataclasses.asdict(self)

    @classmethod
    def from_dict(cls, data: Dict[str, Any]) -> OcrCacheEntry:
        return cls(
            image_id=str(data["image_id"]),
            image_sha256=str(data["image_sha256"]),
            ocr_engine=str(data.get("ocr_engine", "ppocr")),
            model_names=list(data.get("model_names", [])),
            device=str(data.get("device", "cpu")),
            polygons=list(data.get("polygons", [])),
            raw_text=str(data.get("raw_text", "")),
            latency_ms=float(data.get("latency_ms", 0.0)),
            preprocessing_version=str(data.get("preprocessing_version", "v1")),
        )

    @property
    def compound_key(self) -> Tuple[str, str, str]:
        """Compound key to prevent stale cache entries when engine or preprocessing changes."""
        return (self.image_sha256, self.ocr_engine, self.preprocessing_version)


class OcrCache:
    """Manager for loading, saving, and querying cached OCR results."""

    def __init__(self, cache_file: Optional[Path | str] = None) -> None:
        self.cache_file = Path(cache_file) if cache_file else None
        self._entries_by_compound: Dict[Tuple[str, str, str], OcrCacheEntry] = {}
        self._entries_by_sha: Dict[str, OcrCacheEntry] = {}
        self._entries_by_id: Dict[str, OcrCacheEntry] = {}

        if self.cache_file and self.cache_file.exists():
            self.load()

    def __len__(self) -> int:
        return len(self._entries_by_compound)

    def load(self, filepath: Optional[Path | str] = None) -> int:
        """Load cache entries from JSONL file."""
        target = Path(filepath) if filepath else self.cache_file
        if not target or not target.exists():
            return 0

        count = 0
        with open(target, "r", encoding="utf-8") as f:
            for line in f:
                line = line.strip()
                if not line:
                    continue
                try:
                    data = json.loads(line)
                    entry = OcrCacheEntry.from_dict(data)
                    self.put(entry)
                    count += 1
                except Exception as ex:
                    logger.warning("Error parsing OCR cache line: %s", ex)
        logger.info("Loaded %d OCR cache entries from %s", count, target)
        return count

    def save(self, filepath: Optional[Path | str] = None) -> None:
        """Save all cache entries to JSONL file using atomic write."""
        target = Path(filepath) if filepath else self.cache_file
        if not target:
            raise ValueError("No target cache file specified for saving.")

        target.parent.mkdir(parents=True, exist_ok=True)
        # Atomic write: write to temp file in same directory and atomic rename
        temp_fd, temp_path = tempfile.mkstemp(dir=target.parent, prefix="ocr_cache_", suffix=".tmp")
        try:
            with os.fdopen(temp_fd, "w", encoding="utf-8") as f:
                for entry in self._entries_by_compound.values():
                    f.write(json.dumps(entry.to_dict(), ensure_ascii=False) + "\n")
            os.replace(temp_path, target)
        except Exception:
            if os.path.exists(temp_path):
                os.unlink(temp_path)
            raise
        logger.info("Saved %d OCR cache entries atomically to %s", len(self._entries_by_compound), target)

    def put(self, entry: OcrCacheEntry) -> None:
        """Store an entry in cache indexed by compound key, SHA-256, and image_id."""
        self._entries_by_compound[entry.compound_key] = entry
        self._entries_by_sha[entry.image_sha256] = entry
        self._entries_by_id[entry.image_id] = entry

    def get(
        self,
        image_sha256: str,
        ocr_engine: str = "ppocr",
        preprocessing_version: str = "v1",
    ) -> Optional[OcrCacheEntry]:
        """Lookup cached entry by compound key."""
        key = (image_sha256, ocr_engine, preprocessing_version)
        return self._entries_by_compound.get(key)

    def get_by_sha(self, image_sha256: str) -> Optional[OcrCacheEntry]:
        """Lookup cached entry by image SHA-256 (returns latest matching)."""
        return self._entries_by_sha.get(image_sha256)

    def get_by_id(self, image_id: str) -> Optional[OcrCacheEntry]:
        """Lookup cached entry by image ID."""
        return self._entries_by_id.get(image_id)

    def contains(
        self,
        image_sha256: str,
        ocr_engine: str = "ppocr",
        preprocessing_version: str = "v1",
    ) -> bool:
        """Check if image with specified engine configuration is already cached."""
        key = (image_sha256, ocr_engine, preprocessing_version)
        return key in self._entries_by_compound


def compute_image_sha256(image_bytes: bytes) -> str:
    """Compute SHA-256 digest of image bytes."""
    return hashlib.sha256(image_bytes).hexdigest()
