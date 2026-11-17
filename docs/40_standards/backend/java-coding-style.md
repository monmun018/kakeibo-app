# Chuẩn Java Coding Style (Lấy Cảm Hứng Từ Kafka)

## 1. Mục đích và Phạm vi

Tài liệu này là nguồn chuẩn cho phong cách viết và review mã nguồn Java trong backend Kakeibo (`backend/src/main/java` và `backend/src/test/java`).

Mục tiêu của chuẩn này là:
- Tách bạch rõ **quy tắc cơ học** (do static checks kiểm tra tự động) khỏi **quy tắc đọc hiểu** (do developer và agent review đánh giá theo ngữ cảnh).
- Giữ quyền chủ động ngắt dòng cho tác giả để làm nổi bật cấu trúc tham số hoặc luồng điều phối chính, thay vì để formatter tự động ép gãy dòng làm mờ ranh giới logic.
- Cung cấp mã tiêu chí ổn định (`JAVA-WRAP`, `JAVA-FLOW`, `JAVA-NAMES`, `JAVA-DOCS`) để cả reviewer lẫn runner review tự động trỏ về cùng một chuẩn.

Chuẩn này áp dụng cho toàn bộ mã nguồn Java viết tay trong `main` và `test`. Static checks trong Gradle (`spotlessCheck`, `checkstyleMain`, `checkstyleTest`) được nối vào `./gradlew check`:
- `./gradlew spotlessApply` chỉ sắp xếp import, xóa whitespace cuối dòng và đảm bảo newline cuối file (không viết lại thân Java).
- `./gradlew checkstyleMain checkstyleTest` kiểm tra các quy tắc cơ học trên toàn bộ mã nguồn Java (`main` và `test`).

---

## 2. Tầng 1 — Quy tắc cơ học (Static Checks)

Mỗi quy tắc cơ học chỉ có một công cụ chịu trách nhiệm trong pipeline Gradle:
- **Spotless**: Sắp xếp và chuẩn hóa import, xóa whitespace cuối dòng, đảm bảo newline cuối file. Không dùng bước formatter viết lại thân code Java.
- **Checkstyle**: Kiểm tra các quy tắc cú pháp trên cả `main` và `test` source viết tay.

Bộ quy tắc cơ học bắt buộc:
1. **Indent 4 dấu cách** cho mỗi cấp block. Không dùng ký tự tab để indent.
2. **Dấu ngoặc mở `{` cùng dòng** với khai báo class, method, constructor hoặc câu lệnh điều khiển (`if`, `for`, `while`, `try`, `catch`, `switch`).
3. **Mỗi statement trên một dòng** riêng biệt (không gộp nhiều câu lệnh trên cùng một dòng).
4. **Import tường minh**: Không dùng wildcard import (`import ...*`), không có import trùng lặp hoặc import dư thừa.

---

## 3. Quy tắc ngắt dòng và mốc mềm 120 cột

### 3.1. Mốc mềm 120 cột
- Dùng **120 cột** làm mốc mềm cho code (khuyến khích đặt ruler 120 cột trong IDE).
- **Không** áp đặt ngưỡng cứng độ dài dòng, độ dài method hay độ dài file trong CI.
- Cho phép dòng dài hơn 120 cột khi việc giữ nguyên giúp đọc thuận hơn, ví dụ: chuỗi format của log có nhiều key-value, URL tham chiếu dài, hoặc literal khó ngắt.
- Javadoc và tài liệu trong comment được ngắt theo ý nghĩa đoạn văn, không ép gãy giữa URL hoặc giữa cụm từ làm đứt mạch đọc.

### 3.2. Hai kiểu bố trí đối số hợp lệ

Cả hai kiểu **nằm ngang trên một dòng** và **xếp dọc từng đối số** đều hợp lệ. Tác giả chọn kiểu giúp người đọc thấy rõ điều quan trọng nhất tại vị trí đó.

#### Kiểu 1: Gọi hàm ngắn trên một dòng
Phù hợp khi số lượng tham số ít, tên tham số/giá trị đã tự rõ nghĩa, và việc giữ trên một dòng giúp người đọc lướt nhanh qua luồng xử lý chính (lấy cảm hứng từ lời gọi `RecordMetadata` trong `KafkaProducer.onCompletion()`).

```java
// Gọn trên một dòng: người đọc thấy ngay hành động ghi nhận kết quả thành công
// mà không bị phân tán bởi 4-5 dòng xuống hàng cho các tham số quen thuộc.
RecordMetadata metadata = new RecordMetadata(topicPartition, baseOffset, batchIndex, timestamp, keySize, valueSize);
```

#### Kiểu 2: Constructor hoặc lời gọi nhiều đối số xếp dọc
Phù hợp khi khởi tạo object nhiều phụ thuộc, cấu hình nhiều tham số cùng kiểu, hoặc đối số lồng nhau (lấy cảm hứng từ `TransactionManager` trong `KafkaProducer.configureTransactionState()`). Xếp dọc giúp dò từng tham số, đối chiếu thứ tự và xem diff theo từng dòng dễ dàng.

```java
// Xếp dọc từng đối số: dễ đối chiếu từng dependency/cấu hình khi số lượng tham số lớn
// hoặc có nhiều tham số cùng kiểu dễ nhầm thứ tự.
TransactionManager transactionManager = new TransactionManager(
    logContext,
    transactionalId,
    transactionTimeoutMs,
    retryBackoffMs,
    apiVersions
);
```

#### Dòng Javadoc dài chứa URL
URL hoặc tham chiếu chuẩn trong Javadoc không cần cắt nhỏ gượng ép để vừa 120 cột:

```java
/**
 * Builds the Gmail search request for a bounded import slice using the configured window and page cursor.
 *
 * @see <a href="https://developers.google.com/workspace/gmail/api/reference/rest/v1/users.messages/list">Gmail API users.messages.list</a>
 */
```

---

## 4. Ranh giới block, tách method và luồng điều phối (Ví dụ Mail Import)

Trong `MailImportRunProcessor.process()`, một lát cắt xử lý trang Gmail gồm ba trách nhiệm khác nhau:
1. **Chuẩn bị và gọi lấy trang** từ Gmail (`EmailSearchRequest` + `inbox.search(...)`).
2. **Loại bỏ các message ID đã ghi nhận trong cùng run** (`alreadyProcessed`, `remainingPageIds`).
3. **Quyết định điều phối tiếp theo**: kiểm tra ngân sách thông điệp (`remainingMessageBudget`), kiểm tra deadline lát cắt (`expired`), ghi log chẩn đoán và quyết định có tiếp tục sang bước pre-filter / chuyển `nextPageToken` hay dừng ở `RunStatus.PARTIAL`.

### Khi nào dùng dòng trống để ngăn block
- Khi mỗi nhóm thao tác chỉ dài vài dòng, thuộc cùng một mức trừu tượng và chưa cần tái sử dụng hoặc đặt tên nghiệp vụ riêng, **dùng một dòng trống** để tách ranh giới giữa bước lấy trang, bước lọc ID trùng trong run và bước ghi log / quyết định tiếp theo.

### Khi nào tách thành method có tên rõ trách nhiệm
- Khi một nhóm thao tác có **đầu vào/đầu ra rõ ràng** và chi tiết thực thi (ví dụ: dựng query + đo thời gian gọi API, hoặc tính tập `remainingPageIds` từ `alreadyProcessed`) bắt đầu che khuất luồng điều phối chính, hãy tách thành helper method có tên mô tả đúng trách nhiệm đó.

### Vì sao điều kiện dừng/retry hoặc chuyển page token phải hiện rõ ở luồng điều phối
- Từ luồng điều phối, reviewer cần thấy khi nào worker dừng, retry, xử lý lại trang hiện tại hoặc chuyển trang. Thể hiện các quyết định này qua nhánh xử lý hoặc lời gọi có tên và hợp đồng rõ ràng.
- Helper có thể giữ chi tiết thực thi. Ví dụ, `finishPartialPage(slice)` cho thấy caller kết thúc một trang còn dở. Helper quyết định có thể xếp lại trang hiện tại hay phải kết thúc run vì đã hết deadline.

```java
// Luồng điều phối giữ các điểm dừng (budget/deadline) hiện rõ ở tầng trên,
// tách phần lấy trang và lọc ID bằng ranh giới rõ ràng.
if (slice.remainingMessageBudget() == 0 || expired(slice)) {
    finish(slice, null, RunStatus.PARTIAL);
    return;
}

EmailPage page = searchCurrentPage(slice, leaseLost);
List<String> remainingPageIds = excludeProcessedMessageIds(slice, page.externalMessageIds());

log.info(
    "Gmail search finished runId={} foundCount={} remainingCount={} hasNextPageToken={}",
    slice.runId(),
    page.externalMessageIds().size(),
    remainingPageIds.size(),
    page.nextPageToken() != null
);
```

---

## 5. Javadoc và Quy ước `Step N`

### 5.1. Javadoc
- Viết Javadoc cho type công khai qua API hoặc ranh giới module và cho phương thức hay constructor có hợp đồng caller cần biết. Nêu rõ trách nhiệm, điều kiện đầu vào và hành vi khi thất bại nếu liên quan.
- Với code nội bộ, giải thích business rule, side effect, thứ tự khóa, transaction hoặc mapping khi tên và kiểu dữ liệu chưa nói rõ. Dùng Javadoc cho hợp đồng của phương thức và comment gần đoạn code cho ràng buộc cục bộ.
- Ưu tiên **ý định, contract, invariant, side effect và constraint**; không lặp lại tên method hay mô tả lại từng dòng code.
- Chỉ dùng `@param`, `@return`, `@throws` khi bổ sung thông tin mà signature/kiểu dữ liệu chưa thể hiện.
- Override giữ nguyên contract có thể dùng `{@inheritDoc}` hoặc bỏ qua Javadoc nếu contract ở supertype đã đầy đủ. Getter/setter hiển nhiên, thành phần do Lombok sinh và record accessor không cần Javadoc riêng trừ khi có thêm ràng buộc.

### 5.2. Quy ước comment `Step N`
- Dùng comment `// Step 1: ...`, `// Step 2: ...` **khi thứ tự thực thi có ý nghĩa nghiệp vụ/kỹ thuật quan trọng hoặc cần điểm neo để tham chiếu trong review/tài liệu** (ví dụ: trình tự acquire lock -> check deadline -> external I/O -> commit state).
- **Không** bắt buộc đánh số `Step N` cho mọi đoạn code tuần tự thông thường khi dòng trống hoặc tên method đã tự giải thích rõ trình tự.

### 5.3. Hằng số và literal không tự giải thích
- Đặt tên cho giá trị có ý nghĩa nghiệp vụ, hợp đồng hoặc định dạng khó suy ra, ví dụ giới hạn file, TTL, bitmask và mã trạng thái. Với regex, ưu tiên named group hoặc biến mô tả phần dữ liệu đang đọc. Giá trị hiển nhiên trong ngữ cảnh như so sánh với `0`, tăng thêm `1` hay đọc byte đầu bằng `bytes[0]` có thể viết trực tiếp.

---

## 6. Bộ tiêu chí Review (Dành cho Reviewer & Agent Runner)

Khi góp ý về độ dễ đọc Java, reviewer và runner trỏ về một trong bốn mã định danh ổn định dưới đây. Mỗi góp ý cần nêu rõ **file/dòng**, **mã tiêu chí**, **điểm gây khó đọc khi review** và **đề xuất cụ thể**. Nếu code đã rõ, không tạo góp ý thừa.

| Mã tiêu chí | Trọng tâm | Trường hợp đáng góp ý | Trường hợp chấp nhận được | Ảnh hưởng đến việc đọc / review |
| :--- | :--- | :--- | :--- | :--- |
| `JAVA-WRAP` | Bố trí đối số, biểu thức và ngắt dòng | Nhiều tham số cùng kiểu hoặc biểu thức lồng nhau bị nén trên một dòng dài khó dò ranh giới; hoặc một lời gọi 2-3 tham số đơn giản bị bẻ xuống dòng rời rạc làm đứt mạch đọc. | Lời gọi ngắn nằm trên một dòng; constructor nhiều tham số xếp dọc mỗi đối số một dòng; dòng log format hoặc URL Javadoc vượt nhẹ 120 cột để giữ nguyên ngữ nghĩa. | Chọn sai kiểu ngắt dòng khiến reviewer mất thời gian đối chiếu thứ tự tham số hoặc bị phân mảnh tầm nhìn khi lướt luồng chính. |
| `JAVA-FLOW` | Ranh giới block, tách method và luồng điều phối | Trộn lẫn I/O, lọc dữ liệu và cập nhật trạng thái trong một block đặc không có dòng trống/method tách; hoặc lời gọi helper khiến reviewer khó xác định khi nào worker dừng, retry hay tiếp tục trang. | Dùng dòng trống ngăn các nhóm thao tác ngắn cùng mức trừu tượng; thể hiện quyết định dừng, retry hoặc tiếp tục ở nơi gọi và đóng gói chi tiết trong helper có tên và hợp đồng rõ ràng. | Block trộn trách nhiệm hoặc giấu nhánh dừng khiến reviewer dễ bỏ sót lỗi lease, deadline, retry hoặc side effect ngoài ý muốn. |
| `JAVA-NAMES` | Tên biến trung gian, method và literal | Biểu thức điều kiện hoặc tính toán phức tạp lặp lại/nhồi nhét trực tiếp không có biến trung gian; dùng tên chung chung (`data`, `res`, `flag`) hoặc magic number/regex group trần. | Dùng biến trung gian có tên mang nghĩa nghiệp vụ (`remainingPageIds`, `reusableByExternalId`), tên method phản ánh đúng hành động, hằng số có tên rõ ràng. | Tên mơ hồ hoặc biểu thức trần buộc người đọc phải tự suy diễn lại ngữ nghĩa dữ liệu trước khi kiểm tra logic đúng hay sai. |
| `JAVA-DOCS` | Javadoc contract và comment `Step N` | Thiếu Javadoc ở public boundary hoặc method chứa side effect/transaction/concurrency; Javadoc chỉ lặp lại tên hàm; lạm dụng `Step N` cho code tầm thường hoặc thiếu `Step N` ở chuỗi bước có thứ tự ràng buộc. | Javadoc nêu rõ contract, invariant, side effect; bỏ qua Javadoc ở accessor hiển nhiên; dùng `Step N` đúng chỗ có thứ tự bắt buộc hoặc cần tham chiếu. | Thiếu contract làm reviewer không biết invariant nào phải giữ; comment thừa hoặc sai chỗ gây nhiễu và nhanh chóng lỗi thời so với code. |

---

## 7. Chạy Runner Review Độ Dễ Đọc Java (`tools/review_java_style.py`)

Runner đọc một unified diff và tài liệu chuẩn này để xuất báo cáo JSON mang tính **advisory** (không sửa repo, không chạy tool và không làm fail static checks khi model lỗi hoặc hết ngân sách).

### 7.1. Chạy cục bộ và kiểm thử với Fake Provider
Từ thư mục gốc repo (máy đã `codex login --device-auth`), **khuyến nghị chạy theo batch 1–3 file** (`--whole-file --batch-size 1..3` hoặc `--files ... --batch-size 1..3`) để model đọc trọn vẹn ngữ cảnh file và tránh bỏ sót hunk lớn hoặc hết timeout:

```bash
git diff origin/master...HEAD -- backend/ > /tmp/java-review.diff
python3 tools/review_java_style.py \
  --diff /tmp/java-review.diff \
  --whole-file \
  --batch-size 2 \
  --rules docs/40_standards/backend/java-coding-style.md \
  --output /tmp/java-review-report.json \
  --provider codex \
  --model gpt-5.6-luna
```

Hoặc truyền danh sách file trực tiếp theo batch 1–3 file:

```bash
python3 tools/review_java_style.py \
  --files backend/src/main/java/.../FileA.java backend/src/main/java/.../FileB.java \
  --batch-size 2 \
  --rules docs/40_standards/backend/java-coding-style.md \
  --output /tmp/java-review-report.json \
  --provider codex \
  --model gpt-5.6-luna
```

Để kiểm thử cục bộ không gọi model, dùng `--provider fake --model fake-local` (có thể kèm `--fake-response path/to/payload.json`).

### 7.2. Cấu hình và Quy trình PR
- Runner mặc định `--provider codex` (`codex exec -s read-only --ephemeral -c model_reasoning_effort="low"`) và `--model gpt-5.6-luna` (có thể đổi qua `JAVA_REVIEW_PROVIDER` / `JAVA_REVIEW_MODEL`; dùng `codex-default` để lấy model trong `~/.codex/config.toml`).
- Các giới hạn và tham số batch mặc định: `--batch-size 1` (khuyến nghị `1–3` file/batch khi dùng `--whole-file` hoặc `--files`), `--timeout-seconds` (`JAVA_REVIEW_TIMEOUT_SECONDS=90`, mặc định `90` giây mỗi batch), `--max-input-chars` (`JAVA_REVIEW_MAX_INPUT_CHARS=40000` cho chế độ diff), `--max-findings` (`JAVA_REVIEW_MAX_FINDINGS=10`), và `--output-schema` ràng buộc cấu trúc JSON đầu ra (`codex exec` không hỗ trợ cờ giới hạn output token riêng).
- Reviewer có thể dùng runner khi cần thêm góc nhìn về độ dễ đọc. Đưa finding có ảnh hưởng đến PR vào review, kèm file và lý do. CI chạy static checks độc lập. Với thay đổi liên quan đến dữ liệu tài chính, auth, migration hoặc concurrency, ưu tiên review hành vi và dẫn kết quả kiểm thử phù hợp.

### 7.3. Cách Đọc Báo Cáo JSON
- `status`:
  - `completed`: review thành công (`findings: []` nếu code đã rõ).
  - `skipped`: không có hunk Java hợp lệ (ví dụ chỉ sửa tài liệu/file xóa/file generated) hoặc input vượt `max_input_chars`.
  - `unavailable`: timeout, lỗi provider hoặc output sai schema; `findings` là `[]` và không suy đoán `usage`.
- `usage`: dữ liệu token từ provider hoặc `null` nếu provider không trả về.
- `findings`: danh sách `{ path, line, ruleId, reason, suggestion }` đã được lọc theo `ruleId` hợp lệ và đúng dòng thay đổi phía `head`.
