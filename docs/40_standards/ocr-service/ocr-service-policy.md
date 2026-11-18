# Quy Tắc OCR Service (`ocr-service`)

## 1. Mục đích và Phạm vi

Tài liệu này là nguồn chuẩn cho quy ước mã nguồn Python, giao thức dữ liệu huấn luyện/đánh giá và kiểm thử trong dịch vụ `ocr-service/` (FastAPI + PaddleOCR + JP KIE).

## 2. Quy tắc Coding Style Python

- Tuân thủ **PEP 8**.
- Viết type annotations rõ ràng cho các hàm, method và Pydantic schema (`ocr-service/app/schemas.py`).
- Giữ module nhỏ gọn, tách bạch theo trách nhiệm:
  - `app/`: API FastAPI, pipeline chuẩn hóa OCR, schemas và HTTP server.
  - `app/adapters/`: Các adapter suy luận OCR/VLM tách biệt khỏi pipeline lõi.
  - `app/jp_kie/`: Trích xuất thực thể hóa đơn tiếng Nhật.
  - `training/`: Chuẩn bị dữ liệu, chia split và huấn luyện ranker.

## 3. Giao thức Dữ liệu Huấn luyện & Đánh giá (Anti-Leakage)

- Bảo toàn đầy đủ `polygon_id`, tọa độ và giá trị thô của bản ghi dữ liệu.
- **Chống rò rỉ dữ liệu (`MUST NOT`)**:
  - Không tự động chèn trường tổng hợp `currency` (như `currency: JPY`) vào ground truth khi dữ liệu gốc không có.
  - Không để bất kỳ mẫu hoặc nhóm thuộc tập `exposed` (benchmark/exploratory) lọt vào `blind_test`; giữ `train`, `dev` và `blind_test` tách rời theo nhóm (`group-disjoint`).
  - Xóa sạch toàn bộ ground-truth annotation khi tạo đầu vào OCR không nhãn (`to_unlabeled_ocr_input`) và chỉ áp dụng augmentation trên tập `train`.
- Các bất biến này được kiểm tra tự động trong `ocr-service/tests/test_jp_training_data.py`.

## 4. Quản lý Artifact, Dữ liệu và Secret

- **Không** commit ảnh biên lai thật, dataset huấn luyện (`ocr-service/data/*`), model weights/artifacts (`ocr-service/artifacts/`, `*.catboost`, `catboost_info/`) hoặc file môi trường (`ocr-service/deploy/ocr.env`) vào Git.
- Tuân thủ các quy tắc bảo vệ dữ liệu cá nhân tại [Quy tắc bảo mật, secret và dữ liệu kiểm thử](../security/privacy-and-test-data-policy.md).

## 5. Kiểm thử trước khi mở PR

Khi thay đổi mã nguồn trong `ocr-service/`, chạy test suite cục bộ:

```bash
cd ocr-service
source .venv/bin/activate
pytest
```
