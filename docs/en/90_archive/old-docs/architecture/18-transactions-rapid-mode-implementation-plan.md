# Transactions Rapid Mode Implementation Plan

## 1. Muc tieu
- Chuyen `/transactions/new` thanh che do ghi chep nhanh (Rapid Mode) de nhap lien tiep.
- Giu Batch Mode lam fallback trong giai doan chuyen doi.
- Dam bao trang thai luu ro rang tren tung giao dich.

## 2. Pham vi implementation
- Frontend only (Next.js):
  - `frontend/src/app/transactions/new/page.tsx`
  - `frontend/src/i18n/translations.ts`
- Khong thay doi API backend o v1.

## 3. Interaction model duoc chon
### Rapid Mode (mac dinh)
1. Nhap `So tien (currency theo vi)`
2. Chon `Danh muc` (hoac `To account` neu transfer)
3. Chon `Tai khoan` (neu can)
4. `Save & Next` hoac Enter
5. Composer reset amount/note, giu context type/category/account

### Batch Mode (fallback)
- Giu man multi-add hien tai cho user can nhap theo lo.

## 4. Ke hoach trien khai tuan tu
### Phase 1 - Mode switch foundation
- Them toggle `Rapid | Batch` tren man tao giao dich moi.
- Mac dinh `Rapid`.
- Ho tro query `?mode=rapid|batch`.
- Batch flow hien tai van chay nguyen ven.

### Phase 2 - Rapid composer
- Composer 1 giao dich:
  - Amount (primary)
  - Category/To account
  - Account
  - Type icon toggle
  - Note (optional)
- Nhan Enter de save nhanh.
- Currency hien trong label amount theo account.

### Phase 3 - Save certainty + feed
- Moi save tao item trong `Recent Captured`:
  - `Processing`
  - `Saved`
  - `Failed`
- Item fail co thong bao loi inline.
- Focus quay ve amount sau save thanh cong.

### Phase 4 - Hoan thien
- Bo sung i18n key cho rapid mode (en/ja/vi).
- Chay `npm run lint` (tsc --noEmit).

## 5. Kiem thu can co
1. Rapid mode save income/expense thanh cong.
2. Rapid mode save transfer thanh cong.
3. Error case hien dung tren feed item.
4. Enter tren amount thuc hien Save & Next.
5. Batch mode van hoat dong nhu truoc.
6. Chuyen mode khong mat du lieu dang nhap trong mode hien tai.

## 6. Acceptance criteria
- Nguoi dung nhap lien tiep >= 10 giao dich trong rapid mode ma khong phai scan nhieu vung tren man.
- Sau save thanh cong, amount duoc reset va focus tro lai amount.
- Luon co trang thai ro rang cho giao dich vua submit.
- Batch mode fallback van dung duoc trong cung man.

## 7. Rollout
- Step 1: Ship co san Rapid default + Batch fallback.
- Step 2: Thu thap feedback usage.
- Step 3: Neu rapid on dinh, can nhac doi batch thanh mode phu hoac tach trang rieng.
