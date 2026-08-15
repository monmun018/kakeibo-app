#!/usr/bin/env python3
"""
Scan the entire repository working tree and full Git history (commits, authors, committers, diffs)
for specified keywords or personal email patterns provided via CLI arguments.

Usage:
    python3 scripts/scan_personal_data.py <pattern1> [pattern2 ...]
"""

import subprocess
import sys
import re

def run_cmd(cmd):
    try:
        result = subprocess.run(cmd, capture_output=True, text=True, check=True)
        return result.stdout
    except subprocess.CalledProcessError as e:
        return e.stdout or ""

def scan_working_tree(patterns):
    print("==================================================")
    print("🔍 1. QUÉT WORKING TREE & FILES HIỆN TẠI")
    print("==================================================")
    matches_found = 0
    for pattern in patterns:
        out = run_cmd(["git", "grep", "-in", pattern])
        if out.strip():
            print(f"⚠️ Phát hiện trong working tree (pattern '{pattern}'):")
            for line in out.strip().splitlines():
                if "scan_personal_data.py" in line:
                    continue
                print(f"   {line}")
                matches_found += 1
    if matches_found == 0:
        print("✅ Working tree sạch 100% (không tìm thấy trong bất kỳ file mã nguồn nào)")
    print()
    return matches_found

def scan_git_authors_and_committers(patterns):
    print("==================================================")
    print("🔍 2. QUÉT AUTHOR & COMMITTER TRONG LỊCH SỬ GIT")
    print("==================================================")
    log_format = "%h|%an|%ae|%cn|%ce|%s"
    out = run_cmd(["git", "log", "--all", f"--format={log_format}"])
    matches_found = 0
    
    unique_authors = set()
    for line in out.strip().splitlines():
        if not line:
            continue
        parts = line.split("|", 5)
        if len(parts) < 6:
            continue
        commit_hash, an, ae, cn, ce, subject = parts
        unique_authors.add(f"Author: '{an}' <{ae}> | Committer: '{cn}' <{ce}>")
        
        for pattern in patterns:
            if re.search(pattern, an, re.IGNORECASE) or re.search(pattern, ae, re.IGNORECASE) or \
               re.search(pattern, cn, re.IGNORECASE) or re.search(pattern, ce, re.IGNORECASE):
                print(f"⚠️ Phát hiện trong commit metadata [{commit_hash}]: {subject}")
                print(f"   Author: {an} <{ae}> | Committer: {cn} <{ce}>")
                matches_found += 1
                
    print("📋 Danh sách tất cả Author / Committer từng xuất hiện trong toàn bộ lịch sử:")
    for a in sorted(unique_authors):
        print(f"   • {a}")
        
    if matches_found == 0:
        print("\n✅ Không có email/tên cá nhân nào bị lộ trong Author/Committer metadata")
    print()
    return matches_found

def scan_git_history_diffs(patterns):
    print("==================================================")
    print("🔍 3. QUÉT TOÀN BỘ NỘI DUNG DIFFS / CODE TRONG QUÁ KHỨ")
    print("==================================================")
    matches_found = 0
    for pattern in patterns:
        out = run_cmd(["git", "log", "--all", "-G" + pattern, "--oneline"])
        filtered_lines = [l for l in out.strip().splitlines() if l.strip()]
        if filtered_lines:
            print(f"⚠️ Phát hiện pattern '{pattern}' trong các commit quá khứ:")
            for line in filtered_lines:
                print(f"   Commit: {line}")
                matches_found += 1
    if matches_found == 0:
        print("✅ Toàn bộ lịch sử commit diffs sạch 100%")
    print()
    return matches_found

def main():
    if len(sys.argv) < 2:
        print("Cách dùng: python3 scripts/scan_personal_data.py <pattern1> [pattern2 ...]")
        print("Ví dụ: python3 scripts/scan_personal_data.py myemail@gmail.com myname")
        sys.exit(1)
        
    patterns = sys.argv[1:]
    print(f"🚀 Bắt đầu quét các mẫu: {patterns}\n")
    wt_count = scan_working_tree(patterns)
    author_count = scan_git_authors_and_committers(patterns)
    diff_count = scan_git_history_diffs(patterns)
    
    print("==================================================")
    print("📊 TỔNG KẾT KẾT QUẢ QUÉT:")
    print(f"   • Working tree: {wt_count} phát hiện")
    print(f"   • Git metadata (Author/Committer): {author_count} phát hiện")
    print(f"   • Git commit history diffs: {diff_count} phát hiện")
    print("==================================================")

if __name__ == "__main__":
    main()
