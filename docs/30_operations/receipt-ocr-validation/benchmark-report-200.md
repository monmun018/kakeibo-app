# Báo Cáo Benchmark OCR Engine (200 Hóa Đơn Thực Tế)

## 1. Thông tin tổng quan & Tập dữ liệu

- **Tập dữ liệu**: Hugging Face [`llm-jp/jawildtext`](https://huggingface.co/datasets/llm-jp/jawildtext) (subset `receipt_kie`, split `train`).
- **Số lượng mẫu**: **200 hóa đơn** tiếng Nhật thực tế (ảnh chụp camera, ánh sáng phức tạp, nghiêng, nếp gấp, phông chữ hóa đơn POS đa dạng).
- **Ground Truth**: Cung cấp đầy đủ nhãn trường cấu trúc (`store_name`, `date`, `total_amount`, `tax_amount`, `currency`) cùng tọa độ polygon và text từng dòng phục vụ đo Character Error Rate (CER).
- **Engine OCR đánh giá**: PaddleOCR v3.7.0 (`PP-OCRv6_small_det` + `PP-OCRv6_small_rec`, GPU acceleration).
- **Thời gian thực hiện**: 2026-09-13.
- **Môi trường thực thi**: Docker container `kakeibo-receipt-ocr` (Cuda/GPU, Python 3.12).

---

## 2. Kết quả Benchmark Định Lượng

| Chỉ số (Metric) | Kết quả | Ghi chú |
| :--- | :---: | :--- |
| **Tổng số mẫu (Total Samples)** | **200** | 100% từ tập `llm-jp/jawildtext` |
| **Mẫu suy luận thành công** | **200 (100%)** | Không có mẫu bị lỗi sập/crash |
| **Mẫu thất bại (Failed)** | **0 (0%)** | |
| **Mẫu bỏ qua (Skipped)** | **0 (0%)** | |
| **Độ trễ p50 (p50 Latency)** | **547.66 ms** | ~0.55s mỗi hóa đơn |
| **Độ trễ p95 (p95 Latency)** | **1,115.73 ms** | ~1.12s trong tình huống tải lớn/ảnh phân giải cao |
| **Độ trễ trung bình (Mean Latency)** | **565.19 ms** | |
| **Tỷ lệ lỗi ký tự (Mean CER)** | **27.87%** | Đo khoảng cách Levenshtein trên toàn bộ văn bản OCR |
| **Exact Match trung bình các trường** | **57.38%** | Tính trên 4 trường cốt lõi (Date, Total, Currency, Merchant) |

---

## 3. Phân rã độ chính xác theo từng trường (Field-level Accuracy)

| Trường dữ liệu | Độ chính xác (Exact Match) | Đánh giá & Rút ra từ dữ liệu |
| :--- | :---: | :--- |
| **Đơn vị tiền tệ (`currency`)** | **94.50%** | Nhận diện xuất sắc ký hiệu `¥`, `円`, `￥`. |
| **Ngày giao dịch (`transaction_date`)** | **84.50%** | Nhận diện và chuẩn hóa tốt các định dạng ngày Nhật (`YYYY年MM月DD日`, `YYYY/MM/DD`, `YYYY-MM-DD`). |
| **Tổng tiền thanh toán (`total_amount`)** | **47.00%** | Heuristic OCR bắt trúng `合計`, `Total`, `小計`. Các trường hợp lệch thường do format cột ngang cách xa hoặc thuế suất phức tạp (10% vs 8%). |
| **Tên cửa hàng (`merchant_name`)** | **3.50%** | Heuristic đơn thuần lấy dòng đầu tiên thường trúng tên chi nhánh hoặc logo/slogan ngắn thay vì tên pháp nhân đầy đủ của ground truth. Cần LLM text parser (`GeminiReceiptTextParser`) để trích xuất ngữ nghĩa chính xác. |

---

## 4. Kiểm chứng Fallback & Trạng thái Engine

- Khi kiểm tra engine chưa cấu hình trọng số (`paddleocr_vl`): runner trả về rõ ràng `ENGINE_UNAVAILABLE` (0 mẫu đo, không giả mạo kết quả 100% exact match).
- Không rò rỉ dữ liệu hay secret: runner chạy hoàn toàn cục bộ trên dataset public và container nội bộ.

---

## 5. Cách tái lập (Reproducibility)

1. Tải 200 mẫu hóa đơn từ Hugging Face (dùng cho benchmark thăm dò ban đầu):
   ```bash
   python3 scripts/download-jawildtext-benchmark.py --count 200 --output-dir ocr-service/data/benchmark_jawildtext_200
   ```
2. Chạy benchmark:
   ```bash
   python3 -m app.benchmark --dataset ocr-service/data/benchmark_jawildtext_200 --engine ppocr
   ```

> [!IMPORTANT]
> **Lưu ý giao thức huấn luyện (Training Protocol Notice):**
> Bộ 200 mẫu tải từ `download-jawildtext-benchmark.py` là bộ benchmark thăm dò rút gọn (đã gán `currency: JPY` và bỏ polygon IDs). Bộ 200 mẫu này được ghi nhận vào Exposure Registry là tập "đã tiếp xúc".
> Đối với quy trình chuẩn bị dữ liệu huấn luyện và chia split sạch bảo vệ rò rỉ dữ liệu (không chứa synthetic currency, giữ nguyên polygon IDs, loại trừ nhóm đã tiếp xúc khỏi blind test), sử dụng script quy chuẩn:
> ```bash
> python3 scripts/prepare-jawildtext-jp.py --output ocr-service/data/jp-receipt
> ```
