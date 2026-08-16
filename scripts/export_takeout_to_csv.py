#!/usr/bin/env python3
"""
Mercari & Merpay Expense Exporter from Google Takeout (.zip / .mbox / .eml)
Parses all transaction notification emails and exports a clean CSV file.
"""

import argparse
import csv
import email
import email.header
import io
import mailbox
import os
import re
import sys
import unicodedata
import zipfile
from collections import Counter, defaultdict
from datetime import datetime

TYPE_MAP = {
    "iD決済でお支払いがありました": ("ID_PAYMENT", "posted"),
    "メルカードのご利用がありました": ("MERCARD_AUTHORIZATION", "pending"),
    "コード決済でお支払いがありました": ("CODE_PAYMENT", "posted"),
    "Mastercardでお支払いがありました": ("MASTERCARD_PAYMENT", "posted"),
    "Apple Payでお支払いがありました": ("APPLE_PAY_PAYMENT", "posted"),
    "ネット決済でお支払いがありました": ("ONLINE_PAYMENT", "posted"),
}

def decode_header_value(value: str) -> str:
    if not value:
        return ""
    decoded = ""
    for part, enc in email.header.decode_header(value):
        if isinstance(part, bytes):
            decoded += part.decode(enc or "utf-8", errors="replace")
        else:
            decoded += str(part)
    return unicodedata.normalize("NFKC", decoded).strip()

def extract_body(msg) -> str:
    body = ""
    if msg.is_multipart():
        for part in msg.walk():
            ctype = part.get_content_type()
            if ctype == "text/plain":
                payload = part.get_payload(decode=True)
                if payload:
                    body = payload.decode("utf-8", errors="replace")
                    break
        if not body:
            for part in msg.walk():
                ctype = part.get_content_type()
                if ctype == "text/html":
                    payload = part.get_payload(decode=True)
                    if payload:
                        body = payload.decode("utf-8", errors="replace")
                        break
    else:
        payload = msg.get_payload(decode=True)
        if payload:
            body = payload.decode("utf-8", errors="replace")
    return unicodedata.normalize("NFKC", body)

def parse_mercari_email(subject: str, body: str) -> dict | None:
    norm_subject = unicodedata.normalize("NFKC", subject).strip()
    if norm_subject not in TYPE_MAP:
        return None

    p_type, default_status = TYPE_MAP[norm_subject]

    tx_m = re.search(r"(?m)^取引番号\s*[:：]\s*(\S+)\s*$", body)
    merchant_m = re.search(r"(?m)^(?:店舗名|加盟店|ネットショップ)\s*[:：]\s*(.+?)\s*$", body)
    amount_m = re.search(r"(?m)^(?:取引金額合計|決済金額|ご利用金額|支払い金額(?:\(税込\)|（税込）)?)\s*[:：]\s*[￥¥]?\s*([0-9,]+)(?:円)?\s*$", body)
    date_m = re.search(r"(?m)^(?:取引日時|決済日時|ご利用日時)\s*[:：]\s*(\d{4})[/年](\d{1,2})[/月](\d{1,2})[日\s]+(\d{1,2}):(\d{2})(?::(\d{2}))?\s*$", body)

    if not (tx_m and merchant_m and amount_m and date_m):
        return None

    tx_id = tx_m.group(1).strip()
    merchant = merchant_m.group(1).strip()
    amount = int(amount_m.group(1).replace(",", ""))

    year = int(date_m.group(1))
    month = int(date_m.group(2))
    day = int(date_m.group(3))
    hour = int(date_m.group(4))
    minute = int(date_m.group(5))
    second = int(date_m.group(6)) if date_m.group(6) else 0

    datetime_str = f"{year:04d}-{month:02d}-{day:02d} {hour:02d}:{minute:02d}:{second:02d}"
    date_str = f"{year:04d}-{month:02d}-{day:02d}"

    credit_m = re.search(r"(?m)^(?:\s*└\s*)?クレジット\s*[:：]\s*[￥¥]?\s*([0-9,]+)", body)
    points_m = re.search(r"(?m)^(?:\s*└\s*)?ポイント\s*[:：]\s*[￥¥P]?\s*([0-9,]+)", body)
    balance_m = re.search(r"(?m)^(?:\s*└\s*)?残高\s*[:：]\s*[￥¥]?\s*([0-9,]+)", body)

    points = int(points_m.group(1).replace(",", "")) if points_m else 0
    balance = int(balance_m.group(1).replace(",", "")) if balance_m else 0
    if credit_m:
        credit = int(credit_m.group(1).replace(",", ""))
    else:
        credit = max(0, amount - points - balance) if (points_m or balance_m) else amount

    return {
        "transaction_id": tx_id,
        "datetime": datetime_str,
        "date": date_str,
        "type": p_type,
        "status": default_status,
        "merchant": merchant,
        "amount_jpy": amount,
        "credit_jpy": credit,
        "points_jpy": points,
        "balance_jpy": balance,
        "subject": norm_subject,
    }

def process_mbox_file(mbox_path: str) -> list[dict]:
    mbox = mailbox.mbox(mbox_path)
    records = []
    for msg in mbox:
        sub = decode_header_value(msg.get("subject", ""))
        if not sub:
            continue
        body = extract_body(msg)
        record = parse_mercari_email(sub, body)
        if record:
            records.append(record)
    return records

def process_eml_dir(dir_path: str) -> list[dict]:
    records = []
    for fname in os.listdir(dir_path):
        if fname.endswith(".eml"):
            fpath = os.path.join(dir_path, fname)
            with open(fpath, "rb") as fp:
                msg = email.message_from_binary_file(fp)
                sub = decode_header_value(msg.get("subject", ""))
                body = extract_body(msg)
                record = parse_mercari_email(sub, body)
                if record:
                    records.append(record)
    return records

def process_zip_file(zip_path: str) -> list[dict]:
    records = []
    with zipfile.ZipFile(zip_path, "r") as z:
        for name in z.namelist():
            if name.endswith(".mbox"):
                data = z.read(name)
                temp_mbox_path = "/tmp/_temp_mercari_takeout.mbox"
                with open(temp_mbox_path, "wb") as tmp:
                    tmp.write(data)
                records.extend(process_mbox_file(temp_mbox_path))
                if os.path.exists(temp_mbox_path):
                    os.remove(temp_mbox_path)
            elif name.endswith(".eml"):
                data = z.read(name)
                msg = email.message_from_bytes(data)
                sub = decode_header_value(msg.get("subject", ""))
                body = extract_body(msg)
                record = parse_mercari_email(sub, body)
                if record:
                    records.append(record)
    return records

def main():
    parser = argparse.ArgumentParser(description="Export Mercari & Merpay expense notifications to CSV.")
    parser.add_argument(
        "--input", "-i",
        default="/Users/quymao/Downloads/mail/takeout-20260815T141146Z-1-001.zip",
        help="Path to Google Takeout .zip, .mbox file, or directory with .eml files"
    )
    parser.add_argument(
        "--output", "-o",
        default="/Users/quymao/Downloads/mercari_expenses_takeout.csv",
        help="Path for exported CSV file"
    )
    args = parser.parse_args()

    input_path = os.path.expanduser(args.input)
    output_path = os.path.expanduser(args.output)

    if not os.path.exists(input_path):
        print(f"Error: Input path not found: {input_path}")
        sys.exit(1)

    print(f"Reading input from: {input_path}")
    if os.path.isdir(input_path):
        records = process_eml_dir(input_path)
    elif input_path.endswith(".zip"):
        records = process_zip_file(input_path)
    elif input_path.endswith(".mbox"):
        records = process_mbox_file(input_path)
    elif input_path.endswith(".eml"):
        with open(input_path, "rb") as fp:
            msg = email.message_from_binary_file(fp)
            sub = decode_header_value(msg.get("subject", ""))
            body = extract_body(msg)
            rec = parse_mercari_email(sub, body)
            records = [rec] if rec else []
    else:
        print(f"Unsupported file format: {input_path}")
        sys.exit(1)

    # Deduplicate by transaction_id (keeping latest if multiple)
    dedup = {}
    for r in records:
        dedup[r["transaction_id"]] = r
    unique_records = list(dedup.values())
    unique_records.sort(key=lambda x: x["datetime"], reverse=True)

    # Write to CSV with UTF-8 BOM
    os.makedirs(os.path.dirname(os.path.abspath(output_path)), exist_ok=True)
    headers = [
        "Mã giao dịch (ID)",
        "Thời gian (DateTime)",
        "Ngày (Date)",
        "Loại giao dịch (Type)",
        "Trạng thái (Status)",
        "Cửa hàng (Merchant)",
        "Số tiền (JPY)",
        "Thanh toán Thẻ (Credit JPY)",
        "Thanh toán Điểm (Points JPY)",
        "Thanh toán Số dư (Balance JPY)",
        "Tiêu đề Email (Subject)"
    ]

    with open(output_path, "w", encoding="utf-8-sig", newline="") as f:
        writer = csv.writer(f)
        writer.writerow(headers)
        for r in unique_records:
            writer.writerow([
                r["transaction_id"],
                r["datetime"],
                r["date"],
                r["type"],
                r["status"],
                r["merchant"],
                r["amount_jpy"],
                r["credit_jpy"],
                r["points_jpy"],
                r["balance_jpy"],
                r["subject"]
            ])

    total_amount = sum(r["amount_jpy"] for r in unique_records)
    type_counts = Counter(r["type"] for r in unique_records)
    type_amounts = defaultdict(int)
    for r in unique_records:
        type_amounts[r["type"]] += r["amount_jpy"]

    monthly_amounts = defaultdict(int)
    monthly_counts = defaultdict(int)
    for r in unique_records:
        m = r["date"][:7]
        monthly_amounts[m] += r["amount_jpy"]
        monthly_counts[m] += 1

    merchant_counts = Counter(r["merchant"] for r in unique_records)

    print("\n" + "="*60)
    print("           BÁO CÁO CHI TIÊU MERCARI & MERPAY")
    print("="*60)
    print(f"Tổng số giao dịch trích xuất: {len(unique_records):,} giao dịch")
    print(f"Tổng số tiền chi tiêu:        ¥{total_amount:,} JPY")
    print(f"File CSV đã lưu tại:          {output_path}")
    print("\n--- PHÂN BỔ THEO HÌNH THỨC THANH TOÁN ---")
    for t, c in type_counts.most_common():
        amt = type_amounts[t]
        print(f"  {t:<22} : {c:3d} giao dịch | ¥{amt:>10,} JPY")

    print("\n--- CHI TIÊU THEO THÁNG ---")
    for m in sorted(monthly_amounts.keys(), reverse=True):
        print(f"  Tháng {m} : {monthly_counts[m]:3d} giao dịch | ¥{monthly_amounts[m]:>10,} JPY")

    print("\n--- TOP 10 CỬA HÀNG CHI TIÊU NHIỀU NHẤT ---")
    for merch, count in merchant_counts.most_common(10):
        print(f"  {merch:<35} : {count:3d} lần")
    print("="*60 + "\n")

if __name__ == "__main__":
    main()
