import asyncio
import base64
import io
import os
import sys
import tempfile
import time
import traceback
from concurrent.futures import ThreadPoolExecutor
from contextlib import asynccontextmanager
from functools import lru_cache
from pathlib import Path
from threading import Lock
from typing import Any

from fastapi import FastAPI, HTTPException, Request
from mangum import Mangum
from pydantic import BaseModel, Field
from PIL import Image, ImageOps

try:
    from pillow_heif import register_heif_opener
    register_heif_opener()
except ImportError:
    pass

from app.ocr_engine import configure_runtime_environment, create_ocr_engine, env_bool, validate_runtime_model_dirs
from app.pipeline import DocumentPipeline
from app.s3_payload import download_s3_payload
from app.schemas import ProcessRequest, ProcessResponse


configure_runtime_environment()


class OcrWarning(BaseModel):
    code: str
    message: str


class ImageOcrRequest(BaseModel):
    fileName: str | None = None
    contentType: str | None = None
    imageBase64: str | None = Field(default=None, min_length=1)
    s3Uri: str | None = Field(default=None, min_length=1)
    bucket: str | None = Field(default=None, min_length=1)
    key: str | None = Field(default=None, min_length=1)


class ImageOcrResponse(BaseModel):
    text: str
    confidenceScore: float
    warnings: list[OcrWarning] = Field(default_factory=list)


_startup_error: str | None = None
_ocr_lock = Lock()
_request_semaphore: asyncio.Semaphore | None = None
_inference_pool: ThreadPoolExecutor | None = None


@asynccontextmanager
async def lifespan(_: FastAPI):
    global _inference_pool, _request_semaphore
    _inference_pool = ThreadPoolExecutor(max_workers=get_threadpool_workers(), thread_name_prefix="ocr")
    _request_semaphore = asyncio.Semaphore(get_max_concurrent_requests())
    warmup_ocr_engine()
    try:
        yield
    finally:
        if _inference_pool is not None:
            _inference_pool.shutdown(wait=True)
            _inference_pool = None
        _request_semaphore = None


app = FastAPI(title="Kakeibo PaddleOCR Service", lifespan=lifespan)


@lru_cache(maxsize=1)
def get_ocr_engine() -> Any:
    return create_ocr_engine()


def warmup_ocr_engine() -> None:
    global _startup_error
    started_at = time.perf_counter()
    try:
        validate_runtime_model_dirs()
        get_ocr_engine()
        elapsed_ms = (time.perf_counter() - started_at) * 1000
        print(f"PaddleOCR engine warmed up in {elapsed_ms:.1f} ms", file=sys.stderr, flush=True)
        _startup_error = None
    except Exception as exc:
        _startup_error = str(exc)
        print(f"PaddleOCR engine warmup failed: {exc}", file=sys.stderr, flush=True)
        traceback.print_exc()


@app.get("/health")
def health() -> dict[str, str]:
    if _startup_error:
        raise HTTPException(status_code=503, detail=f"OCR engine warmup failed: {_startup_error}")
    return {
        "status": "UP",
        "engine": "READY",
        "maxConcurrentRequests": str(get_max_concurrent_requests()),
        "threadPoolWorkers": str(get_threadpool_workers()),
    }


_pipeline: DocumentPipeline | None = None


def get_document_pipeline() -> DocumentPipeline:
    global _pipeline
    if _pipeline is None:
        engine = None
        try:
            engine = get_ocr_engine()
        except Exception:
            engine = None
        _pipeline = DocumentPipeline(ocr_engine=engine)
    return _pipeline


@app.post("/process", response_model=ProcessResponse)
async def process_document(request: ProcessRequest) -> ProcessResponse:
    semaphore = get_request_semaphore()
    queue_timeout_seconds = get_queue_timeout_seconds()
    try:
        await asyncio.wait_for(semaphore.acquire(), timeout=queue_timeout_seconds)
    except TimeoutError as exc:
        raise HTTPException(
            status_code=429,
            detail=(
                "OCR service is busy. Request timed out waiting for capacity "
                f"after {queue_timeout_seconds:.1f}s."
            ),
        ) from exc
    try:
        pipeline = get_document_pipeline()
        loop = asyncio.get_running_loop()
        return await loop.run_in_executor(
            get_inference_pool(),
            pipeline.process,
            request,
        )
    finally:
        semaphore.release()


@app.post("/ocr/image", response_model=ImageOcrResponse)
async def ocr_image(request: Request) -> ImageOcrResponse:
    request_started_at = time.perf_counter()
    image_bytes, file_name, content_type = await extract_request_payload(request)

    if not image_bytes:
        raise HTTPException(status_code=400, detail="Image payload is empty")
    validate_input_size(image_bytes)

    semaphore = get_request_semaphore()
    queue_timeout_seconds = get_queue_timeout_seconds()
    try:
        await asyncio.wait_for(semaphore.acquire(), timeout=queue_timeout_seconds)
    except TimeoutError as exc:
        raise HTTPException(
            status_code=429,
            detail=(
                "OCR service is busy. Request timed out waiting for capacity "
                f"after {queue_timeout_seconds:.1f}s."
            ),
        ) from exc
    try:
        return await run_ocr_pipeline_in_executor(
            image_bytes=image_bytes,
            file_name=file_name,
            content_type=content_type,
            request_started_at=request_started_at,
        )
    finally:
        semaphore.release()


async def extract_request_payload(request: Request) -> tuple[bytes, str | None, str | None]:
    content_type = request.headers.get("content-type", "").lower()
    if content_type.startswith("multipart/form-data"):
        form = await request.form()
        upload = form.get("file")
        if upload is None or not hasattr(upload, "read"):
            raise HTTPException(status_code=400, detail="Multipart payload must include file field")
        image_bytes = await upload.read()
        file_name = getattr(upload, "filename", None)
        upload_content_type = getattr(upload, "content_type", None)
        return image_bytes, file_name, upload_content_type

    try:
        payload = ImageOcrRequest.model_validate(await request.json())
        if payload.s3Uri or (payload.bucket and payload.key):
            image_bytes = download_s3_payload(payload.s3Uri, payload.bucket, payload.key)
            return image_bytes, payload.fileName, payload.contentType
        if not payload.imageBase64:
            raise HTTPException(status_code=400, detail="JSON payload must include imageBase64 or S3 reference")
        image_bytes = base64.b64decode(payload.imageBase64, validate=True)
        return image_bytes, payload.fileName, payload.contentType
    except HTTPException:
        raise
    except Exception as exc:
        raise HTTPException(status_code=400, detail="Invalid OCR request payload") from exc


def preprocess_image_bytes(image_bytes: bytes, file_name: str | None) -> tuple[bytes, str]:
    max_dimension = max(512, int(os.getenv("OCR_IMAGE_MAX_DIMENSION", "1800")))
    jpeg_quality = min(95, max(60, int(os.getenv("OCR_IMAGE_JPEG_QUALITY", "85"))))
    save_optimize = env_bool("OCR_IMAGE_SAVE_OPTIMIZE", False)

    try:
        with Image.open(io.BytesIO(image_bytes)) as image:
            image = ImageOps.exif_transpose(image)
            image.load()

            if image.mode not in ("RGB", "L"):
                image = image.convert("RGB")

            width, height = image.size
            if max(width, height) > max_dimension:
                image.thumbnail((max_dimension, max_dimension), Image.Resampling.LANCZOS)

            output = io.BytesIO()
            suffix = Path(file_name or "receipt.jpg").suffix.lower()
            if image.mode == "L":
                image = image.convert("RGB")
            save_format = "PNG" if suffix == ".png" else "JPEG"
            save_suffix = ".png" if save_format == "PNG" else ".jpg"
            save_kwargs: dict[str, Any] = {}
            if save_optimize:
                save_kwargs["optimize"] = True
            if save_format == "JPEG":
                save_kwargs["quality"] = jpeg_quality
            image.save(output, format=save_format, **save_kwargs)
            processed_bytes = output.getvalue()
            return processed_bytes, save_suffix
    except Exception:
        suffix = Path(file_name or "receipt.png").suffix or ".png"
        return image_bytes, suffix


def run_ocr(image_path: str) -> Any:
    engine = get_ocr_engine()
    with _ocr_lock:
        if hasattr(engine, "predict"):
            try:
                return engine.predict(input=image_path)
            except TypeError:
                print(
                    "PaddleOCR.predict(input=...) is unsupported. Falling back to predict(path).",
                    file=sys.stderr,
                    flush=True,
                )
                return engine.predict(image_path)
            except Exception:
                print("PaddleOCR.predict failed. Falling back to ocr(...).", file=sys.stderr, flush=True)
                traceback.print_exc()
        return engine.ocr(image_path)


def normalize_ocr_output(raw_result: Any) -> tuple[list[str], list[float]]:
    prediction_entries = normalize_prediction_entries(raw_result)
    if prediction_entries:
        prediction_entries.sort(key=lambda item: (item["y"], item["x"]))
        return (
            [item["text"] for item in prediction_entries],
            [item["score"] for item in prediction_entries if item["score"] is not None],
        )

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


def normalize_prediction_entries(raw_result: Any) -> list[dict[str, Any]]:
    if not isinstance(raw_result, list):
        return []

    entries: list[dict[str, Any]] = []
    for prediction in raw_result:
        if not isinstance(prediction, dict):
            continue

        texts = prediction.get("rec_texts")
        scores = prediction.get("rec_scores")
        boxes = prediction.get("rec_boxes")
        if boxes is None:
            boxes = prediction.get("dt_polys")
        if not isinstance(texts, list):
            continue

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

            x = float(index)
            y = float(index)
            if hasattr(boxes, "__len__") and index < len(boxes):
                box = boxes[index]
                try:
                    points = box.tolist() if hasattr(box, "tolist") else box
                    if isinstance(points, list) and points:
                        if isinstance(points[0], list):
                            xs = [float(point[0]) for point in points if len(point) >= 2]
                            ys = [float(point[1]) for point in points if len(point) >= 2]
                            if xs and ys:
                                x = min(xs)
                                y = min(ys)
                        elif len(points) >= 4:
                            x = float(points[0])
                            y = float(points[1])
                except Exception:
                    pass

            entries.append({
                "text": normalized,
                "score": score,
                "x": x,
                "y": y,
            })

    return entries


def env_int(name: str, default: int, minimum: int = 1) -> int:
    raw = os.getenv(name, str(default)).strip()
    try:
        value = int(raw)
    except ValueError:
        value = default
    return max(minimum, value)


def get_threadpool_workers() -> int:
    cpu_count = os.cpu_count() or 1
    default = min(4, cpu_count)
    return env_int("OCR_THREADPOOL_WORKERS", default)


def get_max_concurrent_requests() -> int:
    default = min(2, get_threadpool_workers())
    return env_int("OCR_MAX_CONCURRENT_REQUESTS", default)


def get_queue_timeout_seconds() -> float:
    raw = os.getenv("OCR_REQUEST_QUEUE_TIMEOUT_SECONDS", "10").strip()
    try:
        value = float(raw)
    except ValueError:
        value = 10.0
    return max(0.5, value)


def get_max_input_bytes() -> int:
    default = 8 * 1024 * 1024
    return env_int("OCR_MAX_INPUT_BYTES", default, minimum=1024)


def get_request_semaphore() -> asyncio.Semaphore:
    global _request_semaphore
    if _request_semaphore is None:
        _request_semaphore = asyncio.Semaphore(get_max_concurrent_requests())
    return _request_semaphore


def get_inference_pool() -> ThreadPoolExecutor:
    global _inference_pool
    if _inference_pool is None:
        _inference_pool = ThreadPoolExecutor(max_workers=get_threadpool_workers(), thread_name_prefix="ocr")
    return _inference_pool


def validate_input_size(image_bytes: bytes) -> None:
    max_input_bytes = get_max_input_bytes()
    if len(image_bytes) > max_input_bytes:
        raise HTTPException(
            status_code=413,
            detail=f"Image payload exceeds OCR_MAX_INPUT_BYTES ({max_input_bytes} bytes).",
        )


async def run_ocr_pipeline_in_executor(
    *,
    image_bytes: bytes,
    file_name: str | None,
    content_type: str | None,
    request_started_at: float,
) -> ImageOcrResponse:
    loop = asyncio.get_running_loop()
    return await loop.run_in_executor(
        get_inference_pool(),
        process_ocr_request,
        image_bytes,
        file_name,
        content_type,
        request_started_at,
    )


def process_ocr_request(
    image_bytes: bytes,
    file_name: str | None,
    content_type: str | None,
    request_started_at: float,
) -> ImageOcrResponse:
    preprocess_started_at = time.perf_counter()
    processed_bytes, suffix = preprocess_image_bytes(image_bytes, file_name)
    preprocess_elapsed_ms = (time.perf_counter() - preprocess_started_at) * 1000
    with tempfile.NamedTemporaryFile(suffix=suffix, delete=True) as temp_file:
        temp_file.write(processed_bytes)
        temp_file.flush()
        try:
            ocr_started_at = time.perf_counter()
            raw_result = run_ocr(temp_file.name)
            ocr_elapsed_ms = (time.perf_counter() - ocr_started_at) * 1000
            print(
                f"PaddleOCR inference completed fileName={file_name} "
                f"contentType={content_type} inputBytes={len(image_bytes)} processedBytes={len(processed_bytes)} "
                f"preprocessMs={preprocess_elapsed_ms:.1f} inferenceMs={ocr_elapsed_ms:.1f}",
                file=sys.stderr,
                flush=True,
            )
        except Exception as exc:
            print(
                f"PaddleOCR failed for fileName={file_name} "
                f"contentType={content_type} tempFile={temp_file.name}: {exc}",
                file=sys.stderr,
                flush=True,
            )
            traceback.print_exc()
            raise HTTPException(status_code=422, detail=f"PaddleOCR failed: {exc}") from exc

    try:
        normalize_started_at = time.perf_counter()
        text_lines, confidence_values = normalize_ocr_output(raw_result)
        normalize_elapsed_ms = (time.perf_counter() - normalize_started_at) * 1000
        warnings: list[OcrWarning] = []
        if not text_lines:
            warnings.append(OcrWarning(
                code="OCR_TEXT_EMPTY",
                message="PaddleOCR completed but did not extract readable text.",
            ))

        confidence = sum(confidence_values) / len(confidence_values) if confidence_values else 0.0
        total_elapsed_ms = (time.perf_counter() - request_started_at) * 1000
        print(
            f"OCR request finished fileName={file_name} "
            f"textLines={len(text_lines)} confidence={round(confidence, 4)} "
            f"normalizeMs={normalize_elapsed_ms:.1f} totalMs={total_elapsed_ms:.1f}",
            file=sys.stderr,
            flush=True,
        )
        return ImageOcrResponse(
            text="\n".join(text_lines).strip(),
            confidenceScore=round(confidence, 4),
            warnings=warnings,
        )
    except HTTPException:
        raise
    except Exception as exc:
        print(
            f"Failed to normalize OCR output for fileName={file_name}: {exc}",
            file=sys.stderr,
            flush=True,
        )
        traceback.print_exc()
        raise HTTPException(status_code=500, detail=f"Failed to normalize OCR output: {exc}") from exc


warmup_ocr_engine()
handler = Mangum(app, lifespan="off")
