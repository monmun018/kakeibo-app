# Checklist thay đổi kiến trúc backend

Dùng các mục liên quan khi PR thay đổi ranh giới module, contract, persistence hoặc luồng nghiệp vụ. Với PR chỉ di chuyển package hoặc đổi tên, tập trung vào import, wiring và khả năng tương thích.

## Khu vực

- [ ] Khu vực sở hữu thay đổi là gì? (`ledger.transaction`, `ledger.account`, `reporting`, `receipt`, ...)
- [ ] Khu vực nào bị ảnh hưởng trực tiếp hoặc gián tiếp?
- [ ] Khu vực thuộc loại CRUD, domain-sensitive, read-heavy hay workflow/external integration?
- [ ] Có lý do cụ thể để thêm layer, interface, mapper, command, query hoặc event không?
- [ ] Nếu thêm interface, nó có contract nghiệp vụ/xuyên module hoặc cô lập technology biến động không? Nếu chỉ chuyển tiếp một repository, không thêm.

## Boundary và dữ liệu

- [ ] Module khác chỉ gọi application/read contract được công bố, không gọi entity/repository persistence nội bộ.
- [ ] Domain không phụ thuộc HTTP hoặc SDK của provider; dependency framework không đi vào business rule.
- [ ] Financial mutation đi qua canonical write contract nếu có ảnh hưởng transaction/account/balance.
- [ ] Đã xác định transaction boundary, ownership check, idempotency, conflict/locking và rollback.
- [ ] Read model có nguồn dữ liệu và quy tắc diễn giải rõ; snapshot/cache nêu rõ độ trễ chấp nhận được.

## Guardrail và vận hành

- [ ] ArchUnit rule mới bảo vệ invariant/dependency thật, không chỉ tên folder.
- [ ] Có unit test cho policy và integration test cho persistence/contract liên quan.
- [ ] Nếu có concurrent mutation, có test PostgreSQL/Testcontainers và chiến lược retry/conflict rõ.
- [ ] External call không giữ database transaction trong lúc chờ network; client tích hợp được gom theo khu vực thay vì tạo port cho từng lời gọi.
- [ ] Logging/metrics/correlation đủ để điều tra retry, conflict, outbox/job và lệch balance.

## Tài liệu và compatibility

- [ ] Cập nhật tài liệu canonical hoặc ghi rõ tài liệu này chỉ là historical/reference.
- [ ] Không tạo tài liệu thứ hai mô tả cùng một contract.
- [ ] Nếu đổi API/schema, đã có migration/backward-compatibility plan và issue riêng nếu cần.
- [ ] PR mô tả khu vực, boundary bị đổi, kiểm thử và rủi ro vận hành.

Ghi vào PR kết quả kiểm tra, ngoại lệ và rủi ro có ảnh hưởng đến thay đổi.
