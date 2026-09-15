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
import argparse
import copy
import hashlib
import json
import logging
import os
from pathlib import Path
import tempfile
import time
from typing import Any, Dict, List, Optional, Tuple

from app.jp_kie.contracts import OcrDocument, OcrPolygon
from app.image_preprocessing import PREPROCESSING_VERSION

logger = logging.getLogger(__name__)
CACHE_ACTION = "Generate pinned OCR with python -m training.ocr_cache --help"


def identity_sha256(identity: Dict[str, Any]) -> str:
    """Hash the canonical model/config/preprocessing identity."""
    return hashlib.sha256(json.dumps(identity, sort_keys=True, separators=(",", ":")).encode()).hexdigest()


def runtime_package_versions() -> Dict[str, str]:
    """Record installed runtime packages; missing Paddle cannot produce a cache."""
    from importlib.metadata import PackageNotFoundError, version
    versions = {name: version(name) for name in ("paddleocr", "paddlex", "numpy", "Pillow")}
    try:
        versions["paddlepaddle"] = version("paddlepaddle")
    except PackageNotFoundError:
        versions["paddlepaddle-gpu"] = version("paddlepaddle-gpu")
    return versions


def build_runtime_identity(options: Dict[str, Any], *, package_versions: Optional[Dict[str, str]] = None) -> Dict[str, Any]:
    """Pin local detector/recognizer bytes and effective config without host paths.

    Auxiliary orientation/unwarping models are unsupported until their weights
    can also be pinned. Implicit downloads must not masquerade as locked OCR.
    """
    if any(options.get(key) for key in ("use_doc_orientation_classify", "use_doc_unwarping", "use_textline_orientation")):
        raise ValueError("Pinned OCR requires auxiliary orientation/unwarping models disabled")
    hashes = {}
    names = []
    for kind in ("detection", "recognition"):
        name = options.get(f"text_{kind}_model_name")
        directory = options.get(f"text_{kind}_model_dir")
        if not name or not directory or not Path(directory).is_dir():
            raise ValueError(f"Explicit local {kind} model name/directory required")
        root = Path(directory)
        files = sorted(path for path in root.rglob("*") if path.is_file())
        if not files:
            raise ValueError(f"Local {kind} model directory is empty")
        digest = hashlib.sha256()
        for path in files:
            file_hash = hashlib.sha256()
            with path.open("rb") as source:
                for chunk in iter(lambda: source.read(1024 * 1024), b""):
                    file_hash.update(chunk)
            digest.update(json.dumps([path.relative_to(root).as_posix(), file_hash.hexdigest()]).encode())
        names.append(str(name))
        hashes[str(name)] = digest.hexdigest()
    if len(hashes) != 2:
        raise ValueError("Detection and recognition model names must be distinct")
    return {
        "ocr_engine": "ppocr", "model_names": names, "model_sha256": hashes,
        "config": {key: value for key, value in options.items() if not key.endswith("_model_dir")},
        "package_versions": runtime_package_versions() if package_versions is None else package_versions,
        "preprocessing_version": PREPROCESSING_VERSION,
    }


def load_pinned_cache(cache_path: str | Path, identity_path: str | Path) -> OcrCache:
    """Load a generated identity and cache, rejecting incomplete or obsolete pins."""
    identity = json.loads(Path(identity_path).read_text(encoding="utf-8"))
    names = identity.get("model_names", [])
    hashes = identity.get("model_sha256", {})
    if (identity.get("ocr_engine") != "ppocr" or len(names) != 2
            or not identity.get("config", {}).get("device")
            or not identity.get("package_versions")
            or identity.get("preprocessing_version") != PREPROCESSING_VERSION
            or any(not isinstance(hashes.get(name), str) or len(hashes[name]) != 64
                   or any(c not in "0123456789abcdef" for c in hashes[name]) for name in names)):
        raise ValueError(f"Invalid or obsolete OCR identity. {CACHE_ACTION}")
    if not Path(cache_path).is_file():
        raise ValueError(f"OCR cache file missing. {CACHE_ACTION}")
    return OcrCache(cache_path, identity=identity)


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
    identity: Dict[str, Any] = dataclasses.field(default_factory=dict)
    width: int = 0
    height: int = 0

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
            identity=dict(data.get("identity", {})),
            width=int(data.get("width", 0)),
            height=int(data.get("height", 0)),
        )

    @property
    def compound_key(self) -> Tuple[str, str, str, str]:
        """Compound key to prevent stale cache entries when engine or preprocessing changes."""
        identity = self.identity or {"model_names": self.model_names, "device": self.device}
        return (self.image_sha256, self.ocr_engine, self.preprocessing_version, identity_sha256(identity))


class OcrCache:
    """Manager for loading, saving, and querying cached OCR results."""

    def __init__(self, cache_file: Optional[Path | str] = None, *, identity: Optional[Dict[str, Any]] = None) -> None:
        self.cache_file = Path(cache_file) if cache_file else None
        self.identity = copy.deepcopy(identity) if identity is not None else None
        self._entries_by_compound: Dict[Tuple[str, str, str, str], OcrCacheEntry] = {}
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
        if self.identity is not None:
            key = (image_sha256, self.identity["ocr_engine"],
                   self.identity["preprocessing_version"], identity_sha256(self.identity))
            return self._entries_by_compound.get(key)
        # Legacy inspection API: ambiguous model versions must not be selected silently.
        matches = [entry for key, entry in self._entries_by_compound.items()
                   if key[:3] == (image_sha256, ocr_engine, preprocessing_version)]
        return matches[0] if len(matches) == 1 else None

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
        return self.get(image_sha256, ocr_engine, preprocessing_version) is not None


def compute_image_sha256(image_bytes: bytes) -> str:
    """Compute SHA-256 digest of image bytes."""
    return hashlib.sha256(image_bytes).hexdigest()


def _read_image(record: Any, root: Optional[Path]) -> bytes:
    """Resolve the exact prepared image under the dataset root, or fail closed."""
    if root is None or not record.image_path:
        raise ValueError(f"Missing OCR image path/root for {record.image_id}. {CACHE_ACTION}")
    base = Path(root).resolve()
    path = (base / record.image_path).resolve()
    if not path.is_relative_to(base) or not path.is_file():
        raise ValueError(f"Missing or invalid OCR image for {record.image_id}: {path}. {CACHE_ACTION}")
    return path.read_bytes()


def _document(image_id: str, width: int, height: int, polygons: List[Dict[str, Any]], raw_text: str) -> OcrDocument:
    """Restore normalized runtime polygons without inventing confidence or geometry."""
    if width <= 0 or height <= 0:
        raise ValueError(f"OCR dimensions missing. {CACHE_ACTION}")
    result = []
    ids = set()
    for p in polygons:
        box = p.get("box_1000")
        pid = p.get("polygon_id")
        if (not pid or pid in ids or not isinstance(box, (list, tuple)) or len(box) != 4
                or not all(isinstance(v, (int, float)) and 0 <= v <= 1000 for v in box)
                or box[0] >= box[2] or box[1] >= box[3]):
            raise ValueError(f"Invalid OCR polygon geometry/ID. {CACHE_ACTION}")
        ids.add(pid)
        confidence = p.get("confidence")
        if confidence is not None and not (isinstance(confidence, (int, float)) and 0 <= confidence <= 1):
            raise ValueError(f"Invalid OCR confidence. {CACHE_ACTION}")
        result.append(OcrPolygon(
            polygon_id=str(pid), text=str(p.get("text", "")), box_1000=tuple(box),
            confidence=confidence, raw_polygon=p.get("raw_polygon"),
            line_index=int(p.get("line_index", len(result))),
        ))
    return OcrDocument(image_id, width, height, result, raw_text)


def load_ocr_document(record: Any, cache: Optional[OcrCache] = None, root: Optional[Path] = None) -> OcrDocument:
    """Load OCR by current image bytes and explicitly pinned identity, never GT polygons.

    A record without an image path may supply a separate normalized
    ``ocr_document`` for unit fixtures. Supplying a cache disables that shortcut.
    """
    if cache is None and not record.image_path and record.ocr_document is not None:
        doc = record.ocr_document
        return _document(record.image_id, doc["width"], doc["height"], doc["polygons"],
                         doc.get("raw_text") or "\n".join(p["text"] for p in doc["polygons"]))
    if cache is None or not cache.identity:
        raise ValueError(f"Pinned OCR cache identity required for {record.image_id}. {CACHE_ACTION}")
    image_bytes = _read_image(record, root)
    entry = cache.get(compute_image_sha256(image_bytes))
    if entry is None:
        raise ValueError(f"OCR cache missing or model/config/preprocessing mismatch for {record.image_id}. {CACHE_ACTION}")
    if (entry.identity != cache.identity or entry.ocr_engine != cache.identity["ocr_engine"]
            or entry.model_names != cache.identity["model_names"]
            or entry.preprocessing_version != cache.identity["preprocessing_version"]):
        raise ValueError(f"OCR cache provenance mismatch for {record.image_id}. {CACHE_ACTION}")
    return _document(record.image_id, entry.width, entry.height, entry.polygons, entry.raw_text)


def build_ocr_cache(records: Any, cache: OcrCache, root: Path, adapter: Any, *, preprocess: Any = None) -> None:
    """Run the runtime adapter on normalized image bytes and persist resumable OCR results."""
    if not cache.identity:
        raise ValueError(f"Explicit OCR identity required. {CACHE_ACTION}")
    if preprocess is None:
        from app.image_preprocessing import normalize_document_image
        preprocess = normalize_document_image
    from PIL import Image
    import io
    for record in records:
        image_bytes = _read_image(record, root)
        image_hash = compute_image_sha256(image_bytes)
        if cache.get(image_hash) is not None:
            load_ocr_document(record, cache, root)
            continue
        # Reject malformed inputs before runtime fallback could fabricate dimensions.
        with Image.open(io.BytesIO(image_bytes)) as image:
            image.verify()
        started = time.perf_counter()
        document, warnings = adapter.extract_ocr_document(preprocess(image_bytes), image_id=record.image_id)
        if document is None:
            raise ValueError(f"OCR failed for {record.image_id}: {warnings}. {CACHE_ACTION}")
        entry = OcrCacheEntry(
            image_id=record.image_id, image_sha256=image_hash,
            ocr_engine=cache.identity["ocr_engine"], model_names=cache.identity["model_names"],
            device=cache.identity["config"]["device"],
            polygons=[p.to_dict() for p in document.polygons], raw_text=document.raw_text,
            latency_ms=(time.perf_counter() - started) * 1000,
            preprocessing_version=cache.identity["preprocessing_version"],
            identity=copy.deepcopy(cache.identity), width=document.width, height=document.height,
        )
        _document(record.image_id, entry.width, entry.height, entry.polygons, entry.raw_text)
        cache.put(entry)
        cache.save()


def main() -> int:
    """Generate OCR from prepared images using the same adapter as production."""
    from app import ocr_engine
    from app.adapters.ppocr_adapter import PpocrAdapter
    from training.data import load_split_records

    parser = argparse.ArgumentParser(description="Build pinned runtime OCR cache from receipt images")
    parser.add_argument("--manifest", type=Path, default=Path("data/jp-receipt/split_manifest.json"))
    parser.add_argument("--splits", nargs="+", choices=("train", "dev", "blind_test"), default=["train", "dev"])
    parser.add_argument("--ocr-cache", type=Path, required=True)
    parser.add_argument("--ocr-identity", type=Path, required=True)
    args = parser.parse_args()
    identity = build_runtime_identity(ocr_engine.ocr_engine_options(prefer_local_dirs=True))
    records = [record for split in args.splits for record in load_split_records(args.manifest, split)]
    if not records:
        parser.error("No records in requested splits")
    cache = OcrCache(args.ocr_cache, identity=identity)
    adapter = PpocrAdapter(ocr_engine.create_ocr_engine(prefer_local_dirs=True))
    build_ocr_cache(records, cache, args.manifest.parent, adapter)
    args.ocr_identity.parent.mkdir(parents=True, exist_ok=True)
    fd, temporary = tempfile.mkstemp(dir=args.ocr_identity.parent, prefix="ocr_identity_", suffix=".tmp")
    try:
        with os.fdopen(fd, "w", encoding="utf-8") as output:
            json.dump(identity, output, ensure_ascii=False, indent=2)
        os.replace(temporary, args.ocr_identity)
    finally:
        if os.path.exists(temporary):
            os.unlink(temporary)
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
