"""
Exploratory benchmark download script for 200 Japanese receipts from JaWildText.

WARNING / PROTOCOL NOTICE:
This script was used for the initial 200-sample exploratory benchmark. It simplifies
records by hardcoding `currency: "JPY"` and dropping polygon IDs and detailed line items.
DO NOT use the output of this script for supervised KIE training!
For canonical dataset preparation, full structure preservation, and clean group-disjoint
split protocols, use `scripts/prepare-jawildtext-jp.py`.
"""

import concurrent.futures
import json
import os
import re
import sys
import time
import urllib.request
from pathlib import Path

DATASET_NAME = "llm-jp/jawildtext"
CONFIG_NAME = "receipt_kie"
SPLIT = "train"
TARGET_DIR = Path("ocr-service/data/benchmark_jawildtext_200")
TOTAL_SAMPLES = 200
PAGE_SIZE = 100

def parse_date(date_val):
    if not date_val:
        return None
    m = re.search(r"(\d{4})[年/\-.](\d{1,2})[月/\-.](\d{1,2})", str(date_val))
    if m:
        return f"{m.group(1)}-{m.group(2).zfill(2)}-{m.group(3).zfill(2)}"
    return str(date_val).strip()

def parse_amount(amt_val):
    if not amt_val:
        return None
    clean = re.sub(r"[¥￥円金\s,]", "", str(amt_val))
    if re.match(r"^\d{1,3}\.\d{3}$", clean):
        clean = clean.replace(".", "")
    try:
        return float(clean)
    except ValueError:
        return None

def extract_raw_text(polygons):
    if not polygons:
        return ""
    # Sort polygons top-to-bottom, then left-to-right
    sorted_polys = []
    for p in polygons:
        text = p.get("text", "")
        pts = p.get("polygon", [])
        if pts and text:
            min_y = min(pt[1] for pt in pts)
            min_x = min(pt[0] for pt in pts)
            sorted_polys.append((min_y, min_x, text))
    sorted_polys.sort(key=lambda item: (item[0], item[1]))
    return "\n".join(item[2] for item in sorted_polys)

def download_image(url, out_path):
    req = urllib.request.Request(url, headers={"User-Agent": "Mozilla/5.0"})
    with urllib.request.urlopen(req, timeout=30) as resp:
        content = resp.read()
    with open(out_path, "wb") as f:
        f.write(content)
    return len(content)

def main():
    TARGET_DIR.mkdir(parents=True, exist_ok=True)
    all_rows = []
    
    print(f"Fetching metadata for {TOTAL_SAMPLES} samples from HuggingFace...")
    for offset in range(0, TOTAL_SAMPLES, PAGE_SIZE):
        length = min(PAGE_SIZE, TOTAL_SAMPLES - offset)
        url = f"https://datasets-server.huggingface.co/rows?dataset=llm-jp%2Fjawildtext&config={CONFIG_NAME}&split={SPLIT}&offset={offset}&length={length}"
        req = urllib.request.Request(url, headers={"User-Agent": "Mozilla/5.0"})
        with urllib.request.urlopen(req, timeout=30) as resp:
            data = json.loads(resp.read().decode("utf-8"))
            rows = data.get("rows", [])
            all_rows.extend(rows)
            print(f"  Fetched {len(rows)} rows (offset={offset}). Total rows so far: {len(all_rows)}")

    print(f"Fetched metadata for {len(all_rows)} samples.")

    download_tasks = []
    metadata_list = []

    for idx, r in enumerate(all_rows[:TOTAL_SAMPLES]):
        row_data = r.get("row", {})
        fields = row_data.get("fields", {})
        store_name = fields.get("store_name", {}).get("value")
        date_raw = fields.get("date", {}).get("value")
        total_raw = fields.get("total_amount", {}).get("value")
        tax_raw = fields.get("tax_amount", {}).get("value")

        date_norm = parse_date(date_raw)
        total_norm = parse_amount(total_raw)
        tax_norm = parse_amount(tax_raw)
        raw_text = extract_raw_text(row_data.get("polygons", []))

        # Ground truth record matching benchmark.py expectations
        gt_data = {
            "sample_index": idx,
            "merchant_name": store_name,
            "transaction_date": date_norm,
            "total_amount": total_norm,
            "currency": "JPY",
            "tax_amount": tax_norm,
            "raw_text": raw_text,
            "source_id": row_data.get("image_id"),
            "filename": row_data.get("filename"),
        }

        prefix = f"sample_{idx:03d}"
        json_path = TARGET_DIR / f"{prefix}.json"
        with open(json_path, "w", encoding="utf-8") as f:
            json.dump(gt_data, f, ensure_ascii=False, indent=2)

        img_info = row_data.get("image", {})
        img_url = img_info.get("src")
        img_path = TARGET_DIR / f"{prefix}.jpg"
        download_tasks.append((idx, img_url, img_path))
        metadata_list.append(gt_data)

    print(f"Created {len(metadata_list)} JSON ground truth files in {TARGET_DIR}.")
    print(f"Downloading {len(download_tasks)} images concurrently...")

    start_time = time.time()
    completed = 0
    with concurrent.futures.ThreadPoolExecutor(max_workers=16) as executor:
        futures = {executor.submit(download_image, url, path): (idx, path) for idx, url, path in download_tasks}
        for future in concurrent.futures.as_completed(futures):
            idx, path = futures[future]
            try:
                size = future.result()
                completed += 1
                if completed % 20 == 0 or completed == len(download_tasks):
                    print(f"  Downloaded {completed}/{len(download_tasks)} images...")
            except Exception as e:
                print(f"  [ERROR] Failed to download image {idx} ({path}): {e}")

    duration = time.time() - start_time
    print(f"Finished downloading in {duration:.1f}s. Target dir: {TARGET_DIR}")

if __name__ == "__main__":
    main()
