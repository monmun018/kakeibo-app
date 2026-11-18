# Backend Source Organization Design

## Mục tiêu

Refactor backend thành modular monolith theo feature với boundary phản ánh dependency thực tế. Thay đổi phải giảm package scaffold, dependency vòng và import persistence xuyên context, đồng thời giữ nguyên API, hành vi nghiệp vụ và database schema hiện tại.

Thiết kế này áp dụng hướng của issue #33 có chọn lọc. Issue là nguồn định hướng; code và dependency hiện tại là bằng chứng để quyết định boundary cuối cùng.

## Phạm vi và ràng buộc

- Gom `accounts`, `categories`, `transactions` và `budgets` vào bounded context `ledger`.
- Giữ `identity`, `imports` và `receipt` là workflow/module độc lập.
- Giữ `reporting` là read-side module phụ thuộc một chiều vào ledger.
- Thu gọn các layer và package không có implementation hoặc không bảo vệ boundary thật.
- Loại bỏ import entity/repository persistence xuyên bounded context.
- Cập nhật ArchUnit, test package, tài liệu kiến trúc và import Java theo layout mới.
- Giữ nguyên HTTP endpoint, request/response DTO, authorization behavior và error contract.
- Giữ nguyên bảng, cột, foreign key và dữ liệu hiện tại; không thêm Flyway migration.
- Không thêm framework modularity mới. Spring Boot, Java package visibility và ArchUnit là đủ cho phạm vi này.

Ngoài phạm vi:

- Split transactions hoặc thay đổi transaction model.
- Thay đổi balance rules, transfer semantics, import/OCR behavior hay reporting calculation.
- Redesign API hoặc frontend.
- Tối ưu query/database không cần thiết cho việc sửa boundary.
- Duy trì bridge package hoặc deprecated alias cho package Java cũ.

## Hiện trạng và vấn đề cần giải quyết

Backend có tám package context nhưng dependency không tương ứng với tám bounded context độc lập:

- Account, category, transaction và budget cùng sở hữu một graph tài chính, dùng entity và repository của nhau, và có dependency hai chiều.
- `reporting` gọi transaction query handler, trong khi transaction query lại dùng service/port của reporting.
- `imports` và `receipt` điều phối workflow riêng nhưng truy cập trực tiếp persistence của account, category, transaction và identity.
- `UserEntity` được dùng làm quan hệ JPA xuyên nhiều context, khiến persistence model của identity trở thành shared kernel ngầm.
- Outbox entity/repository tổng quát đang nằm trong transaction dù receipt cũng sở hữu và xuất bản event qua bảng đó.
- `TransactionImportSessionEntity` nằm trong transaction nhưng lifecycle được imports sở hữu.
- 89 `package-info.java` tạo nhiều slot `command/query/usecase/policy/event/repository` không có implementation.
- ArchUnit đã tồn tại nhưng rule còn mô tả layout cũ và mới chỉ bảo vệ có chọn lọc một số context.

Đợt refactor phải xử lý các dependency trên, không chỉ đổi prefix package.

## Các phương án đã cân nhắc

### Đổi package theo issue một cách cơ học

Chuyển bốn package vào `contexts.ledger` nhưng giữ toàn bộ port, adapter và dependency hiện tại. Cách này tạo diff lớn nhưng không loại bỏ forwarding abstraction hay dependency vòng. Không chọn.

### Modular monolith theo feature với layer nông

Tổ chức ledger theo feature, chỉ giữ layer và port có trách nhiệm thật; các module workflow giao tiếp qua application contract. Cách này giảm navigation cost mà vẫn giữ domain và persistence boundary có giá trị. Đây là phương án được chọn.

### Hexagonal nghiêm ngặt cho mọi feature

Ép mọi feature có command/query/usecase/port/adapter đầy đủ. Cách này tạo isolation hình thức nhưng tiếp tục nhân số class và mapping không có semantics riêng. Không chọn.

## Kiến trúc đích

```text
kakeibo
├── api
├── bootstrap
├── contexts
│   ├── ledger
│   │   ├── account
│   │   │   ├── application
│   │   │   ├── domain
│   │   │   └── persistence
│   │   ├── category
│   │   │   ├── application
│   │   │   └── persistence
│   │   ├── transaction
│   │   │   ├── application
│   │   │   ├── domain
│   │   │   └── persistence
│   │   └── budget
│   │       ├── application
│   │       └── persistence
│   ├── identity
│   │   ├── application
│   │   └── persistence
│   ├── imports
│   │   ├── application
│   │   ├── parsing
│   │   ├── workflow
│   │   └── persistence
│   ├── receipt
│   │   ├── application
│   │   ├── integration
│   │   ├── workflow
│   │   └── persistence
│   └── reporting
│       ├── application
│       └── persistence
├── platform
│   ├── messaging
│   ├── observability
│   └── security
└── sharedkernel
```

Đây là vocabulary định hướng, không phải yêu cầu tạo mọi thư mục trong cây. Một package chỉ tồn tại khi có class thật. Không tạo `package-info.java` để giữ chỗ.

### Ledger

Account, category, transaction và budget là các feature trong cùng bounded context. Chúng có thể dùng application/domain contract của nhau mà không cần adapter giả chỉ để vượt qua package context cũ.

Persistence luôn nằm sau application/domain contract. Không tạo một port tương ứng một-một với mỗi Spring Data repository; thay vào đó, application dùng store/read contract theo nhu cầu của use case và một persistence adapter có thể phối hợp nhiều repository nội bộ. Các interface đang tồn tại được giữ khi chúng cho phép test use case hoặc thể hiện một thao tác domain; forwarding interface chỉ đổi tên method được gộp.

Quan hệ JPA giữa account, category, transaction và budget được phép vì chúng cùng thuộc ledger. Quan hệ đến identity không được giữ bằng `UserEntity`; các entity ngoài identity lưu `UUID userId` trên cột `user_id`. Thay đổi mapping này không thay đổi schema.

`TransactionApplicationService`/canonical write path tiếp tục là điểm ghi transaction duy nhất. Account balance adjustment, imports và receipt confirm gọi write path này thay vì repository transaction. Không tạo façade mới nếu service hiện tại đã là application contract phù hợp.

Các command/result đang có semantics và tạo test boundary được giữ. Record chỉ lặp lại cùng shape qua nhiều hop mà không validate, transform hay bảo vệ boundary được gộp vào owner gần nhất.

### Identity và authenticated user

Spring Security tiếp tục tạo `UserPrincipal` trong `platform.security`; controller đọc principal và truyền `principal.id()` vào command/query. Luồng này đã explicit nên không tạo thêm `Actor` wrapper chỉ để đáp ứng câu chữ của issue.

Application và domain không import `UserPrincipal`, `SecurityContextHolder` hoặc Spring Security. Khi module cần dữ liệu profile ngoài user ID, nó dùng application read contract hẹp của identity.

Default-category provisioning không truy cập `CategoryRepository` từ identity infrastructure. Registration gọi synchronous `DefaultCategoryProvisioningPort`; adapter do `ledger/category` sở hữu và chỉ dùng `CategoryApplicationService`. Boundary này giữ registration đồng bộ, tránh event giả chỉ có một consumer, và không làm identity biết persistence của ledger. Hành vi observable của registration giữ nguyên.

### Reporting

Reporting là read-side module, không sở hữu lại transaction rules. Calendar, cashflow, net-worth và monthly summary code được đặt theo feature thực sự sở hữu read use case:

- Query chỉ đọc transaction/account data để tạo view báo cáo thuộc reporting.
- Ledger không import reporting application, port hoặc model.
- Reporting đọc qua ledger application read contract hoặc query adapter của chính reporting; không import ledger persistence repository.
- FX conversion thuộc reporting vì đây là presentation/read-model concern, không phải transaction invariant.

Monthly snapshot persistence được giữ khi nó phục vụ read optimization hiện có. Không tạo hoặc xóa snapshot table trong refactor này.

### Imports

Imports sở hữu parse, preview, commit, dedupe và history lifecycle. `TransactionImportSessionEntity` và repository chuyển package ownership sang imports nhưng tiếp tục map cùng bảng.

Multipart và HTTP DTO được giữ ở API/controller boundary. Imports application nhận input thuần Java. Khi commit:

1. Imports load session và validate ownership.
2. Imports resolve account/category qua ledger application read contract.
3. Imports gọi canonical transaction write contract.
4. Imports cập nhật session/history thuộc chính nó.
5. Reporting refresh, nếu vẫn cần đồng bộ, được gọi qua reporting application contract; imports không chạm snapshot repository.

Imports không import ledger/identity/reporting entity hoặc repository.

### Receipt

Receipt tiếp tục sở hữu upload, OCR/LLM parsing, draft, retry, confirm và feedback. `ReceiptOcrApplicationService` là application contract của module; các use case điều phối chi tiết hiện nằm dưới `infrastructure.external.usecase` được chuyển sang package nội bộ `receipt.workflow`. Chúng được phép dùng persistence của chính receipt trong đợt refactor này. Việc chuyển toàn bộ OCR workflow sang các application ports riêng là một refactor độc lập, không cần thiết để sửa boundary xuyên context của issue #33.

Confirm draft resolve account/category qua ledger application contract và ghi bằng canonical transaction write contract. Receipt entity lưu scalar IDs cho user/category/account references khi không cần JPA aggregate traversal. Receipt workflow không import ledger hoặc identity persistence; OCR, LLM, object storage và RabbitMQ tiếp tục là integration nội bộ của receipt.

### Platform outbox

`OutboxEventEntity` và repository là hạ tầng messaging dùng chung, không thuộc transaction domain. Chúng chuyển sang `platform.messaging.outbox` và tiếp tục map bảng `outbox_events`. Receipt publisher dùng component platform này; domain/application chỉ phụ thuộc một event publishing contract hẹp.

## Dependency direction

Các dependency hợp lệ:

```text
api -> application contracts
identity -> sharedkernel/platform contracts
imports -> ledger application + reporting application
receipt -> ledger application + platform integration contracts
reporting -> ledger application/read contracts
ledger -> identity read contract only when profile data is required
application -> domain + outbound contracts
persistence/integration -> application/domain contracts
```

Các dependency bị cấm:

- Context ngoài ledger import `ledger..persistence`.
- Context ngoài identity import `identity..persistence` hoặc `UserEntity`.
- Ledger import reporting, imports hoặc receipt.
- Application/domain import API DTO, controller, `UserPrincipal`, Spring Security hoặc persistence implementation.
- Domain/shared kernel import Spring, Jakarta Persistence hay web framework.

Nếu một dependency application-level tạo cycle, orchestration được chuyển về module sở hữu workflow hoặc sang application event; không giải quyết cycle bằng cách đẩy business type vào `sharedkernel`.

## Error handling và transaction behavior

Các exception nghiệp vụ hiện tại và mapping trong `api.error` giữ nguyên status, error code và response body. Package move không được làm rò rỉ JPA/Spring exception ra API.

Transactional boundary tiếp tục nằm ở application service/use case đang thực hiện mutation. Việc thay `@ManyToOne UserEntity` bằng scalar `userId` không được thay đổi ownership check. Mọi query và mutation vẫn lọc user ID như trước.

Registration/default-category provisioning, import commit và receipt confirm là các flow cần regression test đặc biệt vì chúng đi qua nhiều module. Không chuyển chúng thành eventual consistency trong refactor này.

## Quy tắc đơn giản hóa

- Xóa package scaffold chỉ chứa `package-info.java`.
- Không tạo package `command`, `query`, `usecase`, `policy`, `event` hoặc `repository` nếu feature không có đủ code để package đó mang ý nghĩa.
- Command/query có tối thiểu một trong các giá trị sau mới được giữ riêng: validation boundary, nhiều caller, test seam hoặc vocabulary nghiệp vụ rõ.
- Port chỉ giữ cho database, external service, messaging hoặc module boundary thật.
- Không tạo `Context`, `Utils`, `Manager` hoặc façade tổng quát để gom dependency.
- Method có nhiều filter liên quan được thay bằng query/criteria có tên nghiệp vụ; method đơn giản không bị bọc thêm record chỉ để đồng dạng.
- Named factory/domain operation chỉ được thêm ở state transition có invariant; không thay mọi constructor một cách cơ học.

## ArchUnit

`ArchitectureRulesTest` hiện có được sửa thay vì tạo một bộ rule song song. Bộ rule đích kiểm tra:

1. Không còn package context top-level `accounts`, `categories`, `transactions` hoặc `budgets`.
2. Domain và shared kernel độc lập framework.
3. Controller chỉ gọi application contract, không gọi persistence/integration.
4. Application không phụ thuộc API, platform security principal hoặc persistence implementation.
5. Không có import persistence xuyên context.
6. Chỉ identity persistence được chứa hoặc expose `UserEntity`.
7. Ledger không phụ thuộc reporting/imports/receipt.
8. Reporting/imports/receipt không phụ thuộc ledger persistence.

Rule tập trung vào dependency có ý nghĩa, không enforce việc mọi feature phải có cùng template package.

## Testing và verification

Refactor dùng test hiện tại làm characterization contract. Test package/import được chuyển cùng production class. Bổ sung regression coverage nơi boundary mới thay đổi wiring:

- Account/category/budget/transaction mutation vẫn enforce ownership.
- Transfer và balance adjustment vẫn tạo cùng kết quả.
- Registration vẫn provision default categories đồng bộ.
- Import preview/commit/history vẫn giữ response và dedupe behavior.
- Receipt upload/process/confirm vẫn giữ state transition và canonical transaction write.
- Reporting/calendar/cashflow/net-worth vẫn trả cùng projection.
- ArchUnit pass với dependency graph mới.

Các gate cuối cùng:

1. `cd backend && ./gradlew spotlessApply`
2. `cd backend && ./gradlew spotlessCheck`
3. `cd backend && ./gradlew test`
4. `cd backend && ./gradlew build`
5. `git diff --check`
6. Xác nhận không có file mới trong `db/migration`.

## Trình tự refactor

1. Cập nhật characterization/architecture tests để mô tả dependency đích.
2. Tạo ledger package và chuyển lần lượt category, account, transaction, budget; sửa dependency nội bộ ledger.
3. Thay cross-context `UserEntity` association bằng scalar user ID và sửa identity provisioning boundary.
4. Chuyển reporting về read-side một chiều và loại dependency ledger-to-reporting.
5. Chuyển import-session ownership, tách imports khỏi ledger/identity persistence.
6. Chuyển receipt orchestration về package workflow, tách persistence xuyên context và di chuyển outbox vào platform.
7. Xóa forwarding abstraction/package scaffold còn lại và cập nhật tài liệu canonical.

Mỗi bước phải để test suite chạy được và được commit riêng để giữ diff reviewable. Không giữ compatibility bridge cho package Java cũ.

## Mapping với issue #33

- Gom bốn context tài chính dưới `ledger`: thực hiện.
- Giữ identity/imports/receipt riêng: thực hiện.
- Reporting là projection/read model: thực hiện bằng dependency một chiều.
- Giảm layer/package giả: thực hiện theo evidence, không flatten mọi feature.
- Xóa dependency infrastructure xuyên context: mở rộng đến cả identity, imports, receipt và outbox.
- Thêm ArchUnit: điều chỉnh rule hiện có vì repository đã có ArchUnit.
- Giảm record/parameter plumbing: làm có chọn lọc, không xóa record có semantics/test boundary.
- Truyền principal explicit: giữ `principal.id()` hiện tại; không thêm `Actor` thừa.
- Named domain operations: chỉ áp dụng cho state transition có invariant.
- Giữ API behavior và verification gates: thực hiện.
- Database migration: không cần và không được tạo trong phạm vi này.

## Rủi ro và kiểm soát

- Diff package lớn gây conflict: move theo feature và commit nhỏ, không trộn behavior change.
- Spring bean wiring hỏng sau move: chạy focused tests sau từng feature và full context tests trước khi chuyển module tiếp theo.
- Scalar foreign-key mapping làm mất implicit entity validation: giữ ownership/reference lookup explicit trong application contract và thêm regression test.
- Dependency vòng xuất hiện dưới tên contract mới: ArchUnit khóa direction; không đẩy business contract vào shared kernel để né rule.
- Refactor receipt/import vượt quá một change reviewable: tách theo workflow nhưng giữ chung design; mỗi commit phải compile và test độc lập.

## Tiêu chí hoàn thành

Thiết kế hoàn thành khi source phản ánh package đích, không còn persistence import xuyên context, không còn package scaffold rỗng, dependency reporting một chiều, API/schema/hành vi không đổi, tài liệu canonical được cập nhật và toàn bộ verification gate pass.
