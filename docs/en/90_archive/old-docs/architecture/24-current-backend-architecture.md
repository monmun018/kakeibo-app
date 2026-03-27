# Current Backend Architecture

## Summary
- Backend hiện tại là một Spring Boot monolith, nhưng code đã được tổ chức theo hướng bounded-context + hexagonal/DDD.
- Cấu trúc package chính:
  - `com.example.kakeibo.api`
  - `com.example.kakeibo.contexts`
  - `com.example.kakeibo.platform`
  - `com.example.kakeibo.sharedkernel`
  - `com.example.kakeibo.bootstrap`
- Mức độ hoàn thiện DDD hiện tại là `hybrid`:
  - `identity`, `categories`, `budgets`, `accounts`, `transactions`, `reporting` đã đi khá gần strict hexagonal.
  - `receipt` và `imports` vẫn là hai context còn nợ kỹ thuật lớn nhất.

## Package Structure

```text
com.example.kakeibo
├── api
│   ├── contract
│   ├── controller
│   ├── error
│   └── mapper
├── bootstrap
├── contexts
│   ├── accounts
│   ├── budgets
│   ├── categories
│   ├── identity
│   ├── imports
│   ├── receipt
│   ├── reporting
│   └── transactions
├── platform
│   ├── config
│   ├── observability
│   └── security
└── sharedkernel
    └── domain
```

Mỗi context hiện được tổ chức gần như cùng một khuôn:

```text
contexts/<context>
├── application
│   ├── command
│   ├── port
│   ├── query
│   └── usecase
├── domain
│   ├── event
│   ├── model
│   ├── policy
│   └── repository
└── infrastructure
    ├── external
    ├── messaging
    └── persistence
```

Ngoại lệ:
- `transactions.infrastructure` có thêm `events`
- `receipt.infrastructure` có thêm `llm`, `ocr`, `maintenance`

## Layering Model

### `api`
- Chứa HTTP adapter của hệ thống.
- `api.controller` nhận request, map sang command/query của application layer, rồi map result ra response DTO.
- `api.contract` chứa request/response contract cho HTTP layer.
- `api.error` chứa exception contract và handler mapping.

### `contexts`
- Chứa business logic chia theo bounded context.
- Mỗi context cố gắng giữ hướng phụ thuộc:
  - controller -> application
  - application -> domain + application ports
  - infrastructure -> implements ports

### `platform`
- Chứa technical cross-cutting concerns.
- Hiện gồm:
  - `security`
  - `observability`
  - `config`

### `sharedkernel`
- Chứa domain primitive và shared types dùng liên context.
- Ví dụ: `Currency`, `CategoryType`.

## Current Context Map

| Context | Responsibility | Current State |
|---|---|---|
| `identity` | auth, register/login/refresh/reset, profile | đã hexagonal hóa đáng kể |
| `accounts` | account lifecycle, balance adjustment, balance projection trigger | boundary tốt hơn, giao tiếp ledger qua port |
| `categories` | category lifecycle, ordering, delete guard | application đã sạch khỏi persistence trực tiếp |
| `budgets` | budget set/query, spending summary | query model và dependency qua port |
| `transactions` | ledger write model, transaction query, projection/outbox | context DDD tốt nhất hiện tại |
| `reporting` | monthly summary, calendar reporting, snapshots | đã bỏ direct persistence ở application |
| `receipt` | OCR, parse, draft/confirm/feedback | còn là technical debt lớn |
| `imports` | PDF import preview/commit/history | còn là technical debt lớn |

## Context Interaction

```mermaid
flowchart TB
    Client["Client / Frontend"] --> API["api.controller"]

    subgraph Identity["contexts.identity"]
        IApp["application"]
        IPort["application.port"]
        IDomain["domain"]
        IInfra["infrastructure"]
    end

    subgraph Categories["contexts.categories"]
        CApp["application"]
        CPort["application.port"]
        CDomain["domain"]
        CInfra["infrastructure"]
    end

    subgraph Budgets["contexts.budgets"]
        BApp["application"]
        BPort["application.port"]
        BDomain["domain"]
        BInfra["infrastructure"]
    end

    subgraph Accounts["contexts.accounts"]
        AApp["application"]
        APort["application.port"]
        ADomain["domain"]
        AInfra["infrastructure"]
    end

    subgraph Transactions["contexts.transactions"]
        TApp["application"]
        TPort["application.port"]
        TDomain["domain"]
        TInfra["infrastructure"]
    end

    subgraph Reporting["contexts.reporting"]
        RApp["application"]
        RPort["application.port"]
        RDomain["domain"]
        RInfra["infrastructure"]
    end

    API --> IApp
    API --> CApp
    API --> BApp
    API --> AApp
    API --> TApp
    API --> RApp

    IApp --> IPort
    IApp --> IDomain
    IPort --> IInfra

    CApp --> CPort
    CApp --> CDomain
    CPort --> CInfra

    BApp --> BPort
    BApp --> BDomain
    BPort --> BInfra

    AApp --> APort
    AApp --> ADomain
    APort --> AInfra

    TApp --> TPort
    TApp --> TDomain
    TPort --> TInfra

    RApp --> RPort
    RApp --> RDomain
    RPort --> RInfra

    IApp -. "default category provisioning" .-> CPort
    AInfra -. "adapter calls transaction app" .-> TApp
    BPort -. "spending totals" .-> TInfra
    RApp -. "calendar queries" .-> TApp
```

## What Is Already Good

### 1. API layer is acting as adapter
- Với các context đã refactor, HTTP DTO ở `api.contract` không còn là contract nội bộ của application layer.
- Controller map request/response, còn application layer xử lý command/query/result riêng.

### 2. Application layers use ports
- `identity`, `categories`, `budgets`, `accounts`, `transactions`, `reporting` đều đã có `application.port`.
- Persistence/external integrations được đẩy xuống `infrastructure`.

### 3. `transactions` domain đã sạch hơn theo bounded-context rule
- Domain của `transactions` không còn phụ thuộc trực tiếp vào `accounts.domain.WalletAccount`.
- Context này đã dùng local type như `LedgerAccountRef` để tránh leak aggregate liên context.

### 4. Cross-context calls đã dịch qua adapter/port nhiều hơn
- `accounts` không gọi thẳng vào persistence của `transactions`.
- `identity` không còn tự ghi default category bằng repository của context khác; việc đó đi qua provisioning port.

### 5. Có architecture guardrails bằng ArchUnit
- Dự án đã có test kiến trúc để chặn dependency ngược về legacy packages.
- Domain layer bị cấm phụ thuộc Spring Web/Data/JPA.
- Controller bị cấm truy cập trực tiếp `infrastructure.persistence`.
- Một nhóm context application hiện đã bị cấm phụ thuộc `api.contract` và infrastructure implementation.

## Architecture Guardrails

Hiện tại các quy tắc chính đang được kiểm bằng `ArchitectureRulesTest`:
- cấm legacy packages:
  - `ledger..`
  - `persistence..`
  - `auth..`
  - `observability..`
  - `config..`
  - `api.service..`
- `domain` không phụ thuộc:
  - Spring
  - Spring Web
  - Spring Data
  - JPA
- `api.controller` không truy cập trực tiếp:
  - `contexts..infrastructure.persistence..`
  - `contexts..infrastructure.events..`
- selected application contexts không phụ thuộc:
  - `api.contract..`
  - `contexts..infrastructure.persistence..`
  - `contexts..infrastructure.events..`
  - `contexts..infrastructure.llm..`
  - `contexts..infrastructure.ocr..`
- `transactions.domain` không phụ thuộc domain của context khác

## Current Technical Debt

### P1. `receipt` is still a god application service
- `contexts.receipt.application.ReceiptOcrService` hiện phụ thuộc cùng lúc vào:
  - `api.contract.receipt.*`
  - `UserPrincipal`
  - `MultipartFile`
  - OCR adapter
  - LLM parser
  - object storage
  - nhiều repository/entity của `receipt`, `accounts`, `categories`, `transactions`, `identity`
  - application service của `accounts`
  - snapshot service của `reporting`
- Hệ quả:
  - application layer đang trộn HTTP contract, orchestration, persistence, external I/O và cross-context policy.
  - boundary `application -> port -> infrastructure` gần như chưa được áp dụng thực sự cho context này.

### P1. `imports` is still coupled to web DTOs and persistence entities
- `contexts.imports.application.TransactionImportService` hiện phụ thuộc trực tiếp vào:
  - `api.contract.imports.*`
  - `UserPrincipal`
  - `MultipartFile`
  - `AccountRepository`, `CategoryRepository`, `TransactionRepository`, `UserRepository`
  - JPA entities của `accounts`, `categories`, `transactions`, `identity`
  - application service của `accounts`
  - snapshot service của `reporting`
- Hệ quả:
  - import flow vẫn là layered service gắn chặt với persistence model.
  - chưa có import-specific ports rõ ràng cho session store, account/category lookup, transaction write, dedupe policy, projection refresh.

### P1. ArchUnit guardrails are not yet repo-wide
- Rule cấm `application -> api.contract/infrastructure` hiện mới áp cho:
  - `accounts`
  - `identity`
  - `categories`
  - `budgets`
  - `transactions`
  - `reporting`
- `receipt` và `imports` chưa nằm trong rule này vì hiện tại sẽ fail ngay.
- Điều đó có nghĩa là strict-hexagonal chưa được enforced trên toàn backend.

### P2. `identity` application vẫn còn framework/security coupling
- `contexts.identity.application.AuthService` vẫn dùng trực tiếp:
  - `PasswordEncoder`
  - `JwtService`
  - Spring `@Value`
- Đây là coupling chấp nhận được về mặt thực dụng, nhưng chưa phải mức "pure application" nhất.
- Nếu muốn chặt hơn, có thể đổi sang:
  - `PasswordHasher`
  - `TokenIssuer` / `TokenParser`
  - `LoginAttemptGuard`

### P2. `accounts` application vẫn trả domain object ở một số use case
- `WalletAccountApplicationService` hiện vẫn trả trực tiếp `WalletAccount`.
- Cách này không sai trong monolith, nhưng khiến boundary giữa application result và domain result chưa hoàn toàn tách biệt.

### P2. `reporting` vẫn còn dependency nội bộ sang transaction query handlers
- `LedgerReportingApplicationService` hiện gọi `CalendarMonthQueryHandler` và `CalendarDayQueryHandler`.
- Đây đã tốt hơn direct repository access, nhưng vẫn chưa phải read-port độc lập hoàn toàn giữa hai bounded context.

### P3. Một số package con đã có sẵn nhưng chưa được dùng thật rõ
- Các thư mục như `application.command`, `application.query`, `application.usecase`, `domain.model`, `domain.policy`, `domain.repository` đã hiện diện khá đầy đủ.
- Tuy nhiên ở vài context, class vẫn chưa được phân bố nhất quán theo đúng semantic của các package này.

## Recommended Next Steps

1. Refactor `receipt` thành các use case nhỏ:
   - create receipt
   - upload file
   - queue processing
   - get status
   - update draft
   - confirm draft
   - submit feedback

2. Refactor `imports` sang application command/result + ports:
   - preview import
   - commit import
   - import history
   - import detail

3. Sau khi `receipt` và `imports` sạch boundary, mở rộng ArchUnit rule sang toàn bộ `contexts..application..`.

4. Siết chặt hơn các residual debt:
   - identity token/password abstractions
   - application result types ở `accounts`
   - reporting read-port độc lập hơn với `transactions`

## Current Verdict
- Kiến trúc backend hiện tại đã vượt qua mô hình layered CRUD truyền thống.
- Với phần lớn context chính, code đang đi đúng hướng `bounded context + application ports + infrastructure adapters`.
- Tuy vậy, backend chưa đạt mức strict hexagonal đồng đều trên toàn repo vì `receipt` và `imports` vẫn là hai điểm nợ kỹ thuật lớn nhất.
