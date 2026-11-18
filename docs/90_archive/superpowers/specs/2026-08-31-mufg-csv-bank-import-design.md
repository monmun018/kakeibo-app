# Thiết Kế Import CSV Ngân Hàng MUFG

## Trạng thái

Thiết kế này đã được thống nhất cho [GitHub issue #116](https://github.com/monmun018/kakeibo-app/issues/116) và design [sub-issue #123](https://github.com/monmun018/kakeibo-app/issues/123). Phạm vi là một chức năng riêng `Ngân hàng > MUFG` để import CSV của MUFG Direct vào ledger, giữ provenance có thể kiểm chứng, hỗ trợ rule do người dùng cấu hình và dùng MongoDB làm nguồn sự thật cho raw source cùng source dedupe.

PR chứa tài liệu này chỉ mô tả thiết kế. Production code, migration, Docker/Jenkins configuration và test được thực hiện ở các PR sau.

## Bối cảnh

Kakeibo hiện có luồng import PDF tổng quát theo mô hình preview rồi commit. Luồng này chưa phù hợp để mở rộng trực tiếp cho MUFG CSV vì:

- route và UI hiện được tổ chức quanh PDF, không có khu vực ngân hàng/provider riêng;
- account chưa có định danh provider ổn định;
- parsed item chỉ giữ description tổng quát, làm mất cấu trúc `摘要` và `摘要内容` cần cho rule;
- commit hiện gắn source cố định là PDF;
- dedupe hiện dựa trên business field và note, không đủ ổn định cho cùng một dòng xuất hiện trong nhiều lần tải CSV;
- không có khái niệm transaction giữ nguyên dữ liệu ngân hàng so với transaction đã được sửa tay;
- raw source hiện nằm cùng relational metadata, trong khi source payload của các ngân hàng về sau có thể khác schema.

Ba CSV MUFG dùng để phân tích có cùng profile:

- encoding Windows-31J/CP932;
- 9 cột: `日付`, `摘要`, `摘要内容`, `支払い金額`, `預かり金額`, `差引残高`, `メモ`, `未資金化区分`, `入払区分`;
- 226 dòng giao dịch, mỗi dòng có đúng một trong hai cột tiền ra hoặc tiền vào;
- chuỗi running balance liên tục và khớp trên cả ba file;
- `メモ` và `未資金化区分` trống trong các fixture đã phân tích.

Các fixture đưa vào test phải được ẩn danh, không commit dữ liệu tài chính hoặc counterparty thật.

## Quyết định kiến trúc

1. Frontend có khu vực riêng `Ngân hàng > MUFG`, route gốc `/banks/mufg`.
2. Import chỉ hoạt động khi user có account MUFG hợp lệ.
3. Account provider được lưu bằng `SMALLINT` và map qua Java enum có code cố định; không dùng enum ordinal.
4. MUFG parser chỉ parse và validate CSV. Salary, Suica, PayPay, Paidy và pattern tương lai được nhận diện bằng rule động trên `摘要`/`摘要内容`, không hard-code trong parser.
5. Mỗi transaction import có mode `STRICT` hoặc `FLEXIBLE`.
6. Transaction `STRICT` khóa bank-controlled fields và được hiển thị với dấu MUFG. Muốn sửa các field này phải chuyển sang `FLEXIBLE` một cách có xác nhận.
7. Note, category và transfer enrichment không phải bank-controlled fields nên không làm mất `STRICT`.
8. MongoDB là nguồn sự thật cho immutable source payload và source dedupe.
9. PostgreSQL là nguồn sự thật cho account, rule configuration, canonical transaction và trạng thái source mode dùng khi đọc UI.
10. Không lưu hoặc sử dụng `sourceFileHash`; không đưa memo, tên file hoặc source row number vào source payload/hash.
11. Toàn bộ selected source identities được reserve trong MongoDB trước một PostgreSQL batch transaction; idempotency và reconciliation giải quyết commit xuyên hai database.

## Mục tiêu

- Import CSV MUFG theo flow preview-first và không ghi ledger ở bước preview.
- Bắt buộc chọn một account MUFG thuộc user, loại bank và tiền tệ JPY.
- Parse đúng CP932 và 9 cột MUFG đã biết.
- Dedupe ổn định khi cùng một giao dịch xuất hiện trong các file tải theo khoảng thời gian khác nhau.
- Cho user giữ dữ liệu nguồn ở chế độ strict hoặc chủ động chuyển sang flexible để sửa.
- Cho phép reset flexible transaction về dữ liệu MUFG gốc.
- Cho user cấu hình rule linh động dựa trên `摘要` và `摘要内容`.
- Hỗ trợ gợi ý category và chuyển nạp Suica/PayPay/Paidy thành transfer khi có account đích.
- Hiển thị provenance MUFG trên transaction list/detail mà không query MongoDB theo từng dòng.
- Chuẩn bị boundary dùng lại cho provider ngân hàng khác.

## Ngoài phạm vi

- Bank sync hoặc kết nối trực tiếp MUFG API.
- Tự động tạo account mà không có xác nhận của user.
- Tỷ giá hoặc import account không dùng JPY.
- Category classifier dùng ML/LLM.
- Regex tùy ý bằng `java.util.regex` trong rule do user nhập.
- Thay thế hoặc hợp nhất luồng PDF import hiện hữu.
- Dùng file name, file hash hoặc row number làm identity của giao dịch.
- Cam kết logo/trademark MUFG; UI dùng biểu tượng ngân hàng cùng nhãn text phù hợp.

## Thuật ngữ

- **Bank-controlled fields**: ngày giao dịch, account nguồn MUFG, amount, chiều tiền và counterparty được map từ CSV.
- **User enrichment**: note, category, transfer target và các nhãn do user bổ sung mà không thay đổi sự kiện tiền ra/vào do ngân hàng báo cáo.
- **Source payload**: tập cột MUFG ổn định được lưu trong MongoDB để audit, reset và tính source identity.
- **Source row hash**: hash versioned của dữ liệu nguồn đã canonicalize, không chứa user/account/provider.
- **Source document ID**: identity toàn cục của source row trong phạm vi user, account và provider.
- **STRICT**: canonical bank-controlled fields đang khớp source payload và bị khóa.
- **FLEXIBLE**: user được phép sửa bank-controlled fields; transaction không còn dấu MUFG.

## Trải nghiệm người dùng

### Navigation

Desktop và mobile-more có nhóm:

```text
Ngân hàng
└── MUFG
```

Các route dự kiến:

```text
/banks/mufg
/banks/mufg/import
/banks/mufg/rules
/banks/mufg/history
```

### Readiness và account bắt buộc

Trang MUFG kiểm tra account trước khi cho upload:

```text
providerCode = MUFG
type = BANK
currency = JPY
owned by current user
not archived
```

Nếu không có account phù hợp, trang hiển thị empty state và CTA mở form tạo account đã điền sẵn MUFG, Bank và JPY. Import endpoint vẫn phải kiểm tra điều kiện này ở backend; frontend guard không phải security boundary.

Nếu có nhiều account MUFG, user chọn account cụ thể. Provider code không unique theo user.

### Import flow

1. Chọn account MUFG.
2. Chọn CSV.
3. Chọn default mode `STRICT` hoặc `FLEXIBLE`; mặc định là `STRICT`.
4. Tạo preview.
5. Xem các dòng, duplicate status, validation warning và rule đã match.
6. Chấp nhận/bỏ gợi ý category hoặc transfer target.
7. Chọn những dòng cần import.
8. Chọn dedupe behavior `SKIP` hoặc `ABORT`; không cung cấp `ALLOW` cho source row đã có identity giống hệt.
9. Commit.
10. Xem created/skipped/recovered result và liên kết sang transactions/history.

Flexible preview cho phép override bank-controlled fields. Strict preview không render editor cho các field đó. User enrichment luôn được phép ở cả hai mode.

### Salary và các provider đích

Parser không biết khái niệm salary, Suica, PayPay hoặc Paidy. Enabled rules chịu trách nhiệm tạo suggestion.

- Rule salary có thể match `給料`, `賞与` hoặc pattern user chọn và gợi ý income category.
- Không có rule match salary thì không hiện selector/prompt salary riêng.
- Rule Suica/PayPay/Paidy có thể gợi ý target provider hoặc target account.
- Nếu có đúng một account đích hợp lệ, preview có thể preselect transfer suggestion.
- Nếu có nhiều account đích, user phải chọn.
- Nếu chưa có account đích, UI đề xuất tạo account tương ứng nhưng dòng vẫn là expense mặc định.
- User có thể bỏ transfer suggestion và giữ expense.

Chuyển một MUFG outflow thành transfer chỉ bổ sung account đích. Date, source account, amount và outflow direction vẫn khớp CSV nên transaction vẫn `STRICT`.

### Dấu MUFG

Transaction list/detail hiển thị biểu tượng ngân hàng và tooltip `Imported from MUFG CSV` khi:

```text
sourceProviderCode = MUFG
sourceMode = STRICT
```

Dấu này thể hiện provenance và source fidelity trong Kakeibo, không tuyên bố chữ ký số hoặc xác thực trực tuyến từ MUFG.

Transaction `FLEXIBLE` không hiển thị dấu. UI có thể tiếp tục hiển thị thông tin text `Imported from CSV` ở audit/history, nhưng không dùng cùng dấu strict.

## Account provider model

### Persistence

`accounts` thêm:

```sql
provider_code SMALLINT NULL
```

Index:

```sql
CREATE INDEX idx_accounts_user_provider
    ON accounts (user_id, provider_code)
    WHERE provider_code IS NOT NULL;
```

Không dùng PostgreSQL enum để thêm provider mới không bắt buộc migration type. Không dùng JPA ordinal vì việc sắp xếp lại Java enum sẽ làm hỏng dữ liệu.

### Java enum

Java enum dùng code khai báo rõ ràng và không được tái sử dụng:

```java
public enum AccountProvider {
  MUFG((short) 101, "mufg"),
  SMBC((short) 102, "smbc"),
  MIZUHO((short) 103, "mizuho"),
  SUICA((short) 201, "suica"),
  PAYPAY((short) 202, "paypay"),
  PAIDY((short) 301, "paidy");
}
```

Code ranges là convention để đọc dễ hơn, không mang business semantics ngoài enum:

- 100–199: bank;
- 200–299: e-wallet/transit wallet;
- 300–399: card/BNPL provider.

`AttributeConverter<AccountProvider, Short>` map persistence. Converter lookup theo explicit code và fail rõ ràng nếu database chứa code không được hỗ trợ.

Enum metadata định nghĩa account type/currency được phép. Validation diễn ra trong account application service cho create/update; migration không cố encode toàn bộ matrix provider/type/currency thành database constraint.

### Provider catalog API

```http
GET /account-providers
```

Response lấy từ Java enum metadata:

```json
[
  {
    "code": 101,
    "key": "mufg",
    "label": "MUFG",
    "allowedTypes": ["bank"],
    "allowedCurrencies": ["JPY"]
  }
]
```

Frontend không duy trì một danh sách provider độc lập. API account nhận/trả `providerCode` dạng số nullable.

## Kiến trúc tổng quan

```text
MUFG CSV
   │
   ▼
MufgCsvParser ──► preview session (PostgreSQL, TTL)
   │                        │
   │                        ├──► BankImportRuleEngine
   │                        │       └── rules (PostgreSQL JSONB)
   │                        │
   │                        └──► Mongo duplicate lookup
   │
   ▼ commit selected rows
Mongo source reservation
   │  unique source document ID
   ▼
CanonicalTransactionApplicationService
   │
   ├──► transaction + source link + idempotency (PostgreSQL)
   │
   └──► Mongo reservation COMMITTED

Transaction read ──► PostgreSQL source link/mode ──► MUFG badge
Reset command ─────► Mongo immutable payload ──────► PostgreSQL STRICT state
```

Imports context sở hữu provider-specific parsing, preview, rule evaluation, source reservation và orchestration. Ledger context tiếp tục sở hữu canonical account/transaction rules. Mongo adapter không được gọi trực tiếp từ controller hoặc ledger persistence.

Package mục tiêu chỉ tạo khi có implementation thật:

```text
kakeibo.contexts.imports
├── application
│   ├── mufg
│   ├── rules
│   └── port
├── domain
│   ├── source
│   └── rules
└── infrastructure
    ├── csv/mufg
    ├── mongo
    └── persistence/rules
```

## MUFG CSV parser

### Profile detection

MVP hỗ trợ một profile versioned, ví dụ `mufg-direct-csv-v1`.

Parser:

1. nhận bytes, không giả định UTF-8;
2. decode CP932/Windows-31J;
3. parse CSV theo quoting chuẩn;
4. yêu cầu đúng 9 header đã biết sau khi bỏ BOM nếu có;
5. không dựa vào file extension ngoài bước UX validation;
6. không suy account/currency từ file name;
7. dùng target MUFG account làm nguồn currency JPY.

### Mapping

| MUFG | Preview/canonical mapping | Vai trò source |
|---|---|---|
| `日付` | `txnDate` | hash + reset |
| `支払い金額` | expense/outflow, positive canonical amount | hash + reset |
| `預かり金額` | income/inflow, positive canonical amount | hash + reset |
| `摘要` | bank summary | hash + rules |
| `摘要内容` | counterparty source | hash + rules + reset |
| `差引残高` | running balance | hash + validation |
| `メモ` | initial note only | không lưu source/hash |
| `未資金化区分` | source funds status | hash + warning |
| `入払区分` | direction validation | hash + validation |

Counterparty mapping:

```text
normalizeForDisplay(摘要内容) nếu có
normalizeForDisplay(摘要) nếu 摘要内容 trống
```

Parser không tự xóa prefix số hoặc provider-specific token trong details. Rule/display normalization không làm thay đổi Mongo payload.

### Amount và direction

```text
amountSigned = depositAmount - paymentAmount
amount = abs(amountSigned)
```

- Có payment và không có deposit: base direction expense/outflow.
- Có deposit và không có payment: base direction income/inflow.
- Cả hai có giá trị hoặc cả hai trống: row error, không commit.
- `入金`/`振替入金` phải khớp inflow.
- `支払い`/`振替支払い` phải khớp outflow.
- Amount phải lớn hơn 0 và parse được sau khi bỏ separator.

`未資金化区分` trống tạo posting status `posted`. Giá trị không trống tạo warning cần review; MVP không tự suy thành `pending` khi chưa có contract MUFG được xác nhận.

### Balance validation

Parser kiểm tra theo thứ tự CSV:

```text
previousBalance - payment + deposit = currentBalance
```

Balance mismatch tạo warning hoặc error theo profile policy. Running balance không được ghi vào canonical transaction, nhưng được giữ trong source payload và dùng cho dedupe/reset audit.

## Canonicalization và dedupe

### Hash input

Source row hash dùng format versioned, không nối chuỗi mơ hồ. Implementation serialize một canonical object có field order cố định:

```json
{
  "hashVersion": 1,
  "date": "2026-07-02",
  "paymentAmount": "1000",
  "depositAmount": null,
  "runningBalance": "99418",
  "summary": "デビット1",
  "details": "590559 スイカ ケイタイ",
  "fundsStatus": null,
  "direction": "振替支払い"
}
```

String normalization cho hash/rules:

- Unicode NFKC;
- trim;
- collapse chuỗi whitespace thành một ASCII space;
- Latin uppercase dùng `Locale.ROOT`;
- empty string canonicalize thành `null`;
- date thành ISO-8601;
- amount thành integer/decimal canonical string không có thousands separator.

`sourceRowHash = SHA-256(canonical JSON UTF-8)`.

Không đưa các giá trị sau vào hash hoặc Mongo source payload:

- `メモ` vì user có thể sửa trên MUFG;
- file name;
- source file hash;
- source row number;
- preview ID;
- import timestamp.

### Source document identity

Row hash không chứa user/account/provider để có thể test và version độc lập. Mongo document ID đặt row hash vào đúng namespace:

```text
sourceDocumentId = SHA-256(
  userId + "|" + accountId + "|" + providerCode + "|" + sourceRowHash
)
```

Insert document với `_id` này là thao tác dedupe atomic. Không dùng read-then-insert làm concurrency guard.

## MongoDB source registry

### Collection

Collection: `bank_source_documents`.

```json
{
  "_id": "<64-char sha256>",
  "userId": "<uuid>",
  "accountId": "<uuid>",
  "providerCode": 101,
  "schemaVersion": 1,
  "hashVersion": 1,
  "sourceRowHash": "<sha256>",
  "status": "RESERVED",
  "reservationOwner": "<commit command id>",
  "leaseUntil": "<instant>",
  "transactionId": null,
  "payload": {
    "date": "2026/7/2",
    "summary": "デビット１",
    "details": "５９０５５９　スイカ　ケイタイ",
    "paymentAmount": "1,000",
    "depositAmount": null,
    "runningBalance": "99,418",
    "fundsStatus": null,
    "direction": "振替支払い"
  },
  "createdAt": "<instant>",
  "committedAt": null
}
```

`payload`, `sourceRowHash`, account/provider identity, schema version và hash version là immutable. Operational envelope `status`, `reservationOwner`, `leaseUntil`, `transactionId`, `committedAt` được phép thay đổi. `reservationOwner` cho phép retry của cùng commit tiếp tục reservation của chính nó và ngăn commit khác chiếm một reservation còn hiệu lực.

### Indexes

`_id` là unique dedupe guard. Thêm index phục vụ history, ownership cleanup và reconciliation:

```javascript
{ userId: 1, accountId: 1, providerCode: 1, createdAt: -1 }
{ status: 1, leaseUntil: 1 }
{ transactionId: 1 }
```

Index creation phải nằm trong versioned Mongo schema/index initializer và được kiểm tra khi startup/deploy. Không phụ thuộc auto-index creation trong production.

### Retention

- Preview không tạo source document.
- Committed source document được giữ trong suốt vòng đời transaction.
- Soft-delete transaction không xóa source document để vẫn chặn accidental re-import và hỗ trợ restore/audit.
- Permanent purge transaction/account/user enqueue cleanup theo ownership key.
- Cleanup phải idempotent và ghi metric/audit.
- Backup/restore Mongo source registry là một phần của disaster recovery vì reset phụ thuộc dữ liệu này.

## PostgreSQL source link và mode

Mở rộng `transaction_source_metadata` thay vì nhét provenance vào mọi transaction:

```sql
ALTER TABLE transaction_source_metadata
    ADD COLUMN provider_code SMALLINT,
    ADD COLUMN source_document_ref VARCHAR(64),
    ADD COLUMN source_mode SMALLINT;
```

Stable Java codes:

```text
BankSourceMode.STRICT   = 1
BankSourceMode.FLEXIBLE = 2
```

MUFG CSV metadata:

```text
source_type = csv
provider_code = 101
source_document_ref = Mongo _id
source_mode = STRICT | FLEXIBLE
```

Legacy `provider`, `source_file_hash`, `source_row_hash` và `raw_payload_json` tiếp tục phục vụ source type hiện hữu. MUFG CSV để các field legacy này null. Không xóa cột trong cùng feature để tránh trộn data migration không liên quan.

Indexes/constraints:

```text
unique(source_document_ref) where source_document_ref is not null
index(provider_code, source_mode)
source_document_ref length = 64
```

Transaction read port trả source summary từ PostgreSQL để list/detail không query MongoDB theo từng transaction.

## STRICT, FLEXIBLE và reset

### State transitions

```text
CSV commit exact ─────────────► STRICT
CSV commit with bank overrides ► FLEXIBLE

STRICT --confirmed bank edit--> FLEXIBLE
FLEXIBLE --reset from source---> STRICT
```

Không có implicit transition từ `STRICT` sang `FLEXIBLE`.

### Bank-controlled fields

- `txnDate`;
- source MUFG `accountId`;
- `amount`;
- inflow/outflow direction;
- source-derived `counterpartyName`.

### User enrichment

- `note`;
- `categoryId`;
- transfer `toAccountId`;
- chuyển base outflow sang canonical transfer mà không đổi source facts.

Sửa enrichment không đổi mode. Nếu user sửa type theo cách đảo inflow/outflow hoặc xóa transfer để tạo semantics không còn khớp source direction, backend coi đó là bank edit và yêu cầu unlock.

### Edit contract

Transaction mutation bổ sung `confirmSourceUnlock`.

- Strict transaction + bank edit + flag không true: `409 STRICT_SOURCE_LOCKED`.
- Strict transaction + bank edit + flag true: update canonical fields và mode trong cùng PostgreSQL transaction.
- Strict transaction + enrichment-only edit: update bình thường, giữ strict.
- Flexible transaction: update theo validation ledger hiện hữu.

Frontend phải hiển thị consequence trước khi gửi confirmation. Backend không tin việc frontend đã hiển thị dialog; flag chỉ thể hiện explicit command intent.

### Reset contract

`POST /transactions/{transactionId}/reset-from-source`:

1. require owned active transaction và source link;
2. require provider MUFG, mode flexible và source document ref;
3. đọc Mongo document;
4. xác minh `userId`, source `accountId`, provider và committed status;
5. map payload về bank-controlled fields;
6. giữ note, category và compatible transfer target;
7. update transaction + mode strict trong PostgreSQL transaction;
8. apply account balance delta và rebuild report cho ngày/tháng bị ảnh hưởng;
9. trả transaction mới.

Nếu transfer target không còn hợp lệ, reset giữ source outflow nhưng bỏ invalid transfer enrichment và trả warning rõ ràng. Nếu Mongo document thiếu hoặc không khớp ownership, reset không mutation và trả source-integrity error; không tự gắn strict.

## Rule engine động

### Persistence

```sql
CREATE TABLE bank_import_rules (
    id UUID PRIMARY KEY,
    user_id UUID NOT NULL REFERENCES users(id),
    provider_code SMALLINT NOT NULL,
    source_account_id UUID NULL REFERENCES accounts(id) ON DELETE CASCADE,
    name VARCHAR(100) NOT NULL,
    enabled BOOLEAN NOT NULL DEFAULT TRUE,
    priority INTEGER NOT NULL DEFAULT 0,
    condition_json JSONB NOT NULL,
    action_kind SMALLINT NOT NULL,
    suggested_category_id UUID NULL REFERENCES categories(id) ON DELETE SET NULL,
    suggested_target_account_id UUID NULL REFERENCES accounts(id) ON DELETE SET NULL,
    suggested_target_provider_code SMALLINT NULL,
    application_mode SMALLINT NOT NULL,
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL
);
```

`source_account_id=null` áp dụng cho mọi account cùng provider của user. Rule gắn source account cụ thể có precedence cao hơn provider-wide rule khi priority bằng nhau.

Rule gắn `source_account_id` chỉ có ý nghĩa trong vòng đời account đó nên bị xóa cascade khi account bị permanent delete. Reference dùng làm suggestion không sở hữu account/category: `suggested_target_account_id` và `suggested_category_id` dùng `ON DELETE SET NULL` để rule còn tồn tại như một prompt chưa được cấu hình thay vì chặn account/category cleanup.

Stable enum codes được quản lý trong Java, không dùng ordinal:

```text
RuleActionKind.CATEGORY        = 1
RuleActionKind.TRANSFER_TARGET = 2
RuleApplicationMode.SUGGEST    = 1
RuleApplicationMode.AUTO       = 2
```

Ownership validation:

- source account phải thuộc user và khớp provider;
- category phải thuộc user và có type tương thích với base direction;
- target account phải thuộc user, active, JPY và khác source account;
- target provider phải là provider code hợp lệ.

### Condition DSL

Condition JSON được deserialize vào application-owned sealed types. Không truyền `Map<String,Object>` xuyên application boundary.

Leaf condition chỉ được đọc:

```text
summary = 摘要
details = 摘要内容
```

Composite:

```text
all
any
not
```

Operators MVP:

```text
equals
equalsAny
contains
containsAny
startsWith
endsWith
```

Ví dụ salary:

```json
{
  "any": [
    {
      "field": "summary",
      "operator": "equalsAny",
      "values": ["給料", "賞与"]
    },
    {
      "field": "details",
      "operator": "containsAny",
      "values": ["給与", "ボーナス"]
    }
  ]
}
```

Validation giới hạn depth, số node, số values và độ dài pattern để tránh payload lạm dụng. Java regex không được hỗ trợ. Nếu cần regex sau này, thêm operator dùng RE2/J cùng giới hạn riêng.

Rule match trên normalized summary/details nhưng preview phải hiển thị source text gốc.

### Action và conflict resolution

- `CATEGORY`: gợi ý category hoặc, khi template chưa được cấu hình, yêu cầu user chọn category cho những row match.
- `TRANSFER_TARGET`: gợi ý target account trực tiếp hoặc resolve các account có `suggested_target_provider_code`.
- `SUGGEST`: không pre-apply quyết định commit; user chọn trong preview.
- `AUTO`: pre-apply trong preview, nhưng user vẫn có thể bỏ trước commit.

Khi nhiều rule match:

1. source-account-specific trước provider-wide nếu priority bằng nhau;
2. priority giảm dần;
3. mỗi action kind lấy rule hợp lệ đầu tiên;
4. tất cả matched rule được trả cho preview để giải thích;
5. conflict không được âm thầm đổi category/target sau khi user đã override trong preview.

### Templates

System cung cấp versioned templates cho Salary, Suica, PayPay và Paidy. Template là seed definition, không phải logic parser. Khi user enable:

- backend tạo rule thuộc user;
- user có thể sửa condition/action/priority/mode;
- update template hệ thống không overwrite rule user đã customize;
- template mới có thể được đề xuất riêng.

Paidy không bị ép thành e-wallet. Template có thể gợi ý provider/account type card hoặc e-wallet theo account user đã tạo.

## API design

### Setup

```http
GET /banks/mufg/setup
```

Trả eligible MUFG accounts, category options, possible target accounts/providers, rule summary và readiness. Endpoint không trả raw Mongo source.

### Preview

```http
POST /banks/mufg/imports/preview
Content-Type: multipart/form-data
```

Input:

```text
file
accountId
defaultMode = STRICT | FLEXIBLE
```

Preview item:

```json
{
  "rowId": "row-1",
  "sourceRowHash": "...",
  "sourceMode": "STRICT",
  "bankFields": {
    "txnDate": "2026-07-02",
    "summary": "デビット１",
    "details": "５９０５５９　スイカ　ケイタイ",
    "counterpartyName": "590559 スイカ ケイタイ",
    "amount": 1000,
    "direction": "expense",
    "runningBalance": 99418
  },
  "proposal": {
    "type": "expense",
    "categoryId": null,
    "targetAccountId": null
  },
  "matchedRules": [],
  "duplicateStatus": "NEW",
  "warnings": []
}
```

Preview query Mongo theo deterministic document IDs để đánh dấu duplicate nhưng không reserve. Preview session tiếp tục có TTL và ownership như import flow hiện hữu. Memo có thể nằm trong preview session để user dùng làm initial note, nhưng không được copy vào Mongo source payload/hash.

### Commit

```http
POST /banks/mufg/imports/commit
```

```json
{
  "previewId": "...",
  "accountId": "...",
  "dedupeStrategy": "SKIP",
  "items": [
    {
      "rowId": "row-1",
      "sourceMode": "STRICT",
      "categoryId": null,
      "targetAccountId": null,
      "bankFieldOverrides": null
    }
  ],
  "idempotencyKey": "..."
}
```

Backend không tin source hash, mode, proposal hoặc ownership do client gửi; chúng được đối chiếu với preview session và current account/rule/category state. Strict item có bank override bị reject. Flexible item được validate như canonical transaction mutation.

`ALLOW` duplicate không được hỗ trợ vì cùng source identity chỉ được liên kết với một canonical transaction. User muốn ghi thêm có thể tạo manual transaction không có MUFG strict provenance.

Commit response phân biệt ledger result và source finalization:

```json
{
  "created": 10,
  "skipped": 2,
  "sourceRecoveryPending": false,
  "items": []
}
```

`sourceRecoveryPending=true` nghĩa là canonical transaction đã commit nhưng Mongo operational envelope cần reconciler hoàn tất; client không retry như một create mới.

### Rules

```http
GET    /banks/mufg/rules
POST   /banks/mufg/rules
PATCH  /banks/mufg/rules/{ruleId}
POST   /banks/mufg/rules/{ruleId}/delete
GET    /banks/mufg/rule-templates
POST   /banks/mufg/rule-templates/{templateKey}/enable
```

### Transaction source operations

Transaction update contract thêm `confirmSourceUnlock`. Read contract thêm:

```json
{
  "source": {
    "providerCode": 101,
    "providerKey": "mufg",
    "mode": "STRICT",
    "resetAvailable": true
  }
}
```

Reset:

```http
POST /transactions/{transactionId}/reset-from-source
```

## Cross-database commit protocol

### Phase 1: reserve toàn bộ batch trong MongoDB

1. Restore và validate toàn bộ selected rows từ trusted preview session.
2. Recompute canonical payload, row hash và deterministic document ID cho từng row.
3. Tạo một stable `reservationOwner` từ commit command ID.
4. Bulk-reserve mọi source document ID trước khi tạo transaction đầu tiên. Mỗi document insert/upsert vẫn dựa trên unique `_id`; partial bulk result phải được thu thập đầy đủ.
5. Phân loại mỗi identity thành `RESERVED_BY_THIS_COMMAND`, `COMMITTED_DUPLICATE` hoặc `RESERVED_BY_OTHER_COMMAND`.
6. Với `ABORT`, chỉ một committed duplicate hoặc foreign live reservation cũng làm dừng toàn batch. Không mở PostgreSQL transaction; mọi reservation vừa tạo bởi command này được chuyển về failed/releasable bằng compare-and-set trên `reservationOwner`.
7. Với `SKIP`, committed duplicates bị loại khỏi eligible set. Foreign live reservation trả retryable conflict thay vì âm thầm skip một row chưa biết sẽ commit hay fail.
8. Retry cùng command có thể tiếp tục reservation mang cùng `reservationOwner` và không tạo identity mới.

Phase này bảo đảm `ABORT` phát hiện duplicate, kể cả duplicate xuất hiện sau preview, trước khi ledger ghi row đầu tiên.

### Phase 2: một PostgreSQL batch transaction

Sau khi toàn bộ eligible source identities đã được reserve, mở đúng một PostgreSQL transaction cho batch:

1. Tạo mọi canonical transaction eligible với `idempotencyKey = "mufg:" + sourceDocumentId`.
2. Ghi `transaction_source_metadata` với source document ref/mode/provider code.
3. Áp dụng mọi canonical account-balance effect.
4. Ghi kết quả import session cần thiết.
5. Rebuild monthly reporting snapshots cho toàn bộ affected dates.
6. Commit một lần.

Bất kỳ validation, persistence, balance hoặc snapshot failure nào rollback toàn bộ PostgreSQL batch. Vì snapshot rebuild nằm trong cùng transaction với ledger rows, service crash không thể để transaction đã commit nhưng monthly snapshot chưa rebuild.

Nếu `SKIP` loại hết mọi row thì không cần mở PostgreSQL write transaction. `ABORT` giữ all-or-nothing semantics hiện có của PDF import đối với selected batch.

### Phase 3: finalize MongoDB

Sau PostgreSQL commit:

1. Bulk-update các reservation thuộc `reservationOwner` thành `COMMITTED`.
2. Gắn đúng PostgreSQL transaction ID cho từng source document.
3. Nếu một hoặc nhiều finalization fail, response vẫn báo những ledger row đã tạo và đặt `sourceRecoveryPending=true`; reconciler hoàn tất operational envelope.

Không giữ PostgreSQL transaction mở trong lúc chờ Mongo network call. Toàn bộ Mongo reservation xảy ra trước PostgreSQL transaction; Mongo finalization xảy ra sau PostgreSQL commit.

### Failure handling

- Mongo unavailable hoặc reservation phase không hoàn tất: không ghi PostgreSQL; best-effort release reservation thuộc command và trả lỗi retryable.
- `ABORT` gặp committed duplicate ở bất kỳ vị trí nào: không row nào trong selected batch được ghi PostgreSQL.
- `SKIP` gặp committed duplicate: loại row đó trước PostgreSQL batch transaction.
- Mongo document `RESERVED` bởi command khác và còn lease: trả retryable conflict; không ghi partial PostgreSQL batch.
- PostgreSQL validation/snapshot/commit fail sau reservation: rollback toàn bộ PostgreSQL batch; best-effort chuyển mọi reservation của command thành `FAILED`.
- Service chết sau một số reservation nhưng trước PostgreSQL commit: reconciler không tìm thấy ledger idempotency keys và giải phóng toàn bộ stale reservation của command.
- Service chết sau PostgreSQL commit trước Mongo finalization: reservation còn raw payload; retry/reconciler tìm transactions bằng deterministic idempotency keys rồi chuyển documents thành `COMMITTED`.
- Mongo finalization fail sau PostgreSQL commit: HTTP trả rows là created cùng `sourceRecoveryPending=true`, không tuyên bố ledger rollback; reconciliation hoàn tất trạng thái.
- Retry cùng command/source identities không tạo transaction thứ hai.

### Reconciliation

Scheduled reconciliation xử lý reservation hết lease theo `reservationOwner`:

1. load toàn bộ stale reservation của command/batch;
2. tìm PostgreSQL transactions theo deterministic idempotency keys;
3. nếu toàn bộ expected ledger rows/source links tồn tại, finalize Mongo documents và gắn transaction IDs;
4. nếu không ledger row nào tồn tại, đánh dấu batch failed/releasable;
5. nếu chỉ một phần ledger rows tồn tại, báo integrity incident để operator repair; trạng thái này không được tạo bởi designed PostgreSQL batch transaction;
6. không xóa blind reservation chỉ dựa trên thời gian;
7. snapshot không cần reconciliation riêng vì được commit atomically cùng ledger batch;
8. metric hóa reserved age, recovered count, failed count và mismatch count.

## Error contract

Các code cần ổn định để frontend xử lý:

```text
MUFG_ACCOUNT_REQUIRED
MUFG_ACCOUNT_INVALID
MUFG_CSV_ENCODING_UNSUPPORTED
MUFG_CSV_HEADER_MISMATCH
MUFG_CSV_INVALID_ROW
MUFG_BALANCE_MISMATCH
SOURCE_DUPLICATE
SOURCE_RESERVATION_BUSY
SOURCE_REGISTRY_UNAVAILABLE
SOURCE_INTEGRITY_ERROR
STRICT_SOURCE_LOCKED
RULE_CONDITION_INVALID
RULE_REFERENCE_INVALID
```

Parse errors và rule validation trả row/path đủ cụ thể nhưng không log toàn bộ raw financial content. Section-scoped preview/commit failures hiển thị inline; transient success/information dùng notification provider theo frontend policy.

## Security và privacy

- Mọi account/category/rule/transaction lookup enforce current user ownership.
- Mongo query luôn dùng source document ID và kiểm tra lại user/account/provider trong document.
- Không công khai endpoint trả raw source document tổng quát.
- Logs không chứa full payload, counterparty hoặc amount; dùng provider, preview/session ID, document ID prefix và error code.
- Mongo connection dùng authentication/TLS trong production.
- Backup, access control và retention của Mongo được xem như dữ liệu tài chính nhạy cảm.
- Permanent user deletion phải purge Mongo documents theo user ID và tạo audit/metric không chứa payload.

## Observability

Metrics tối thiểu:

```text
mufg_csv_preview_total{result}
mufg_csv_preview_rows{status}
mufg_csv_commit_total{result}
mufg_csv_commit_rows{result}
bank_source_reservation_total{provider,result}
bank_source_reconciliation_total{provider,result}
bank_source_reservation_age_seconds
bank_import_rule_match_total{provider,action_kind}
bank_source_reset_total{provider,result}
```

Không dùng rule name, account ID hoặc user ID làm metric label.

Structured logs/correlation bao gồm request/preview ID, provider code, row count, warning count và source document ID prefix.

## Frontend design

### Pages/components

```text
features/mufg-import
├── MufgSetupGate
├── MufgCsvUpload
├── MufgImportModeSelector
├── MufgPreviewReview
├── RuleSuggestionPanel
├── MufgImportConfirmation
└── MufgImportResult

features/bank-import-rules
├── RuleList
├── RuleEditor
├── ConditionBuilder
└── TemplatePicker
```

Desktop preview dùng table vì comparison/review/import là workflow phù hợp data-table policy. Mobile dùng cards. Rule builder không bắt user viết JSON; UI tạo condition tree với group `all/any/not` và operator được whitelist.

### Strict/Flexible UX

- Mode selector giải thích badge và edit behavior trước upload.
- Strict rows không có bank-field editors.
- Flexible rows có editors và không có MUFG badge.
- Transaction edit hiển thị confirmation trước khi unlock strict source.
- Reset action chỉ hiện cho flexible MUFG transaction có source ref.
- Note/category editor không hiện cảnh báo unlock.
- Tooltip badge dùng wording provenance, không dùng từ ngữ ám chỉ cryptographic verification.

### Rule suggestion UX

- Hiển thị matched rule và action được đề xuất ngay cạnh row.
- Rule `AUTO` được chọn sẵn nhưng có thể bỏ.
- Rule `SUGGEST` yêu cầu user chọn.
- Nếu target provider có nhiều account, bắt buộc chọn một account.
- Nếu chưa có target account, CTA dẫn đến account creation và quay lại preview sau khi tạo.
- Salary/category prompt chỉ xuất hiện khi có matched category rule cần quyết định.

## Configuration và operations

Các environment variable mới:

```text
MONGODB_URI
MONGODB_DATABASE
MONGODB_CONNECT_TIMEOUT
MONGODB_SOCKET_TIMEOUT
BANK_SOURCE_RESERVATION_LEASE_SECONDS
BANK_SOURCE_RECONCILIATION_BATCH_SIZE
```

Local và production compose thêm MongoDB với named volume, healthcheck và authenticated production configuration. Jenkins/build pipelines phải validate compose và chạy integration tests cần MongoDB hoặc Testcontainers.

Spring health/readiness:

- Mongo unavailable làm MUFG import readiness down/degraded;
- core ledger endpoints không bị chặn chỉ vì Mongo unavailable;
- reset/import endpoints fail fast với source-registry error phù hợp.

## Testing strategy

### Parser unit tests

- CP932 decode và exact header.
- Quoted values, comma separators và non-zero-padded date.
- Payment/income mapping.
- Both/neither amount rejection.
- Direction label cross-validation.
- Running balance continuity/mismatch.
- Empty/non-empty funds status behavior.
- Memo được đưa vào preview note nhưng bị loại khỏi source payload/hash.
- Hash không đổi khi file name, row number hoặc memo đổi.
- Hash đổi khi date, amount, direction, summary/details hoặc running balance đổi.
- Anonymized fixture cho các profile row đã quan sát.

### Rule engine tests

- NFKC, case và whitespace normalization.
- Nested all/any/not.
- Mỗi operator whitelist.
- Invalid field/operator/depth/node/value length.
- Account-specific precedence và priority.
- First valid action per kind.
- SUGGEST/AUTO behavior.
- Ownership/category type/target account validation.
- Template copy không bị overwrite khi template system đổi.

### Mongo/source registry tests

- Deterministic ID và unique reservation concurrency.
- Bulk reservation thu thập partial Mongo result và chỉ giữ reservation thuộc đúng `reservationOwner`.
- `ABORT` gặp duplicate ở cuối selected batch không tạo bất kỳ PostgreSQL transaction nào và release reservation đã tạo trước đó.
- `SKIP` loại committed duplicates trước khi mở PostgreSQL batch transaction.
- Foreign live reservation làm cả commit retryable thay vì tạo partial ledger batch.
- Payload/hash immutable sau reservation.
- Valid state transition reserved/committed/failed.
- Retry cùng row không tạo document thứ hai.
- Stale batch recovery khi toàn bộ PostgreSQL transactions tồn tại.
- Stale batch release khi không PostgreSQL transaction nào tồn tại.
- Partial ledger presence được phát hiện như integrity incident.
- Permanent purge theo user/account/transaction.
- Index initializer contract.

Mongo integration tests ưu tiên Testcontainers để chạy cùng behavior/index thực, không thay bằng mock cho unique/reservation semantics.

### Transaction integration tests

- Account MUFG bắt buộc và JPY/type/provider validation.
- Strict commit tạo source link/mode và badge projection.
- Flexible commit không hiển thị badge.
- Note/category/compatible transfer edit giữ strict.
- Bank-field edit thiếu confirmation trả conflict.
- Confirmed edit đổi strict thành flexible atomically.
- Reset khôi phục source facts, giữ enrichment và cập nhật balance/report.
- Missing/mismatched Mongo source không gắn strict.
- Idempotent retry qua failure points của dual-database protocol.
- Ledger rows, balance effects và monthly snapshots commit hoặc rollback cùng một PostgreSQL batch.
- Account permanent delete cascade source-account-specific rules và không bị rule FK chặn.
- Suggested target/category deletion set null đúng contract thay vì xóa provider-wide rule.
- Duplicate SKIP/ABORT batch behavior.

### Frontend tests

- No-MUFG-account gate và prefilled create CTA.
- Multiple MUFG account selector.
- Upload validation và strict default.
- Strict/flexible editors.
- Conditional salary/category prompt.
- Suica/PayPay/Paidy rule suggestions và missing-target CTA.
- AUTO/SUGGEST rule display.
- Strict unlock confirmation.
- MUFG badge visibility.
- Reset success/error notification.
- Mobile card và desktop review table behavior.
- BFF proxy allowlist/multipart policy cho endpoint mới.

### Verification trước implementation PR

```text
cd backend && ./gradlew spotlessCheck
cd backend && ./gradlew test
cd backend && ./gradlew build
cd frontend && npm run lint
cd frontend && npm test
cd frontend && npm run build
docker compose config -q
docker compose -f docker-compose.prod.yml config -q
```

## Rollout

1. Thêm provider catalog/account field và migration mà chưa expose MUFG import.
2. Thêm Mongo infrastructure, index initializer, health và source registry tests.
3. Thêm rule persistence/engine/templates.
4. Thêm parser/preview endpoints sau feature flag hoặc route chưa navigation.
5. Thêm commit protocol/reconciliation/reset và ledger source projection.
6. Thêm frontend `Ngân hàng > MUFG`, rules, badge và transaction edit/reset UX.
7. Enable navigation sau khi staging import/reset/recovery verification hoàn tất.

Nếu rollout cần nhiều PR, mỗi PR phải giữ database/app backward compatibility với trạng thái deploy trước đó. Không deploy UI yêu cầu endpoint/schema chưa có.

## Acceptance criteria

- [ ] Navigation có chức năng riêng `Ngân hàng > MUFG`.
- [ ] Import bị chặn nếu không có owned active MUFG bank account dùng JPY.
- [ ] `provider_code` dùng `SMALLINT` và Java enum explicit code, không dùng ordinal.
- [ ] Provider catalog API là nguồn option cho frontend.
- [ ] Parser đọc CP932 và validate chính xác profile 9 cột MUFG.
- [ ] Parser không hard-code Salary, Suica, PayPay hoặc Paidy.
- [ ] Rule condition được customize qua JSONB DSL trên `摘要`/`摘要内容` và UI builder.
- [ ] Rule action hỗ trợ category và transfer target, SUGGEST/AUTO, priority và conflict resolution rõ ràng.
- [ ] Preview không ghi ledger hoặc reserve source document.
- [ ] MongoDB là authoritative source registry cho payload và row dedupe.
- [ ] Memo, file name, file hash và source row number không nằm trong Mongo source payload/hash.
- [ ] Source document payload/hash bất biến và operational state được reconciliation.
- [ ] Concurrent/retried import của cùng source row không tạo transaction thứ hai.
- [ ] `ABORT` reserve/validate toàn bộ selected source identities trước ledger write và không tạo partial batch khi gặp duplicate.
- [ ] Ledger rows, balance effects và monthly snapshots commit atomically trong một PostgreSQL batch transaction.
- [ ] Strict transaction khóa bank-controlled fields và hiển thị dấu MUFG.
- [ ] Note/category/compatible transfer enrichment không làm mất strict.
- [ ] Confirmed bank edit chuyển strict thành flexible atomically và bỏ dấu MUFG.
- [ ] Reset đọc Mongo source, khôi phục source facts và đưa transaction về strict.
- [ ] Transaction list/detail không N+1 query MongoDB để hiện provenance.
- [ ] Permanent account deletion cascade source-account-specific rules; suggestion references không chặn cleanup.
- [ ] Permanent deletion cleanup Mongo source theo retention policy.
- [ ] Backend/frontend/integration tests bao phủ parser, rules, dedupe, recovery, mode và reset.
- [ ] Local/production compose, health, backup và operational configuration cho Mongo được tài liệu hóa và kiểm tra.

## Những quyết định không còn mở

- Dùng MongoDB thay vì PostgreSQL JSONB làm source payload registry.
- MongoDB chịu trách nhiệm source dedupe; PostgreSQL idempotency chỉ bảo vệ ledger retry.
- Không dùng `sourceFileHash`.
- Không dùng memo trong source identity hoặc Mongo source payload.
- Không dùng row number trong source identity hoặc payload.
- Account provider lưu numeric code qua Java enum.
- Strict/flexible là trạng thái từng transaction, không chỉ import session.
- Mongo source được giữ để flexible transaction có thể reset về strict.
- Rule recognition là dynamic configuration, không phải provider keyword code trong parser.
