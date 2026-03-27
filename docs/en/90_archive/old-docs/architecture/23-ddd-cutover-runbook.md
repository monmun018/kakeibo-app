# DDD Big-bang Cutover Runbook

## Preconditions
- Build/test xanh:
  - `cd backend && ./gradlew test`
  - `cd backend && ./gradlew build`
- Contract lock pass:
  - endpoint mapping snapshot test.
  - architecture rule test (ArchUnit).
- Database backup policy sẵn sàng.

## Cutover Steps
1. Freeze write traffic ở ingress/API gateway.
2. Chụp DB snapshot backup.
3. Deploy backend release DDD package map.
4. Smoke test critical flows:
   - auth login/refresh
   - create/update/delete account/category/transaction
   - reporting monthly/calendar
   - import preview/commit
   - receipt create/process/confirm
5. Mở lại write traffic.

## Reconcile Checklist
- API endpoint mapping không lệch snapshot.
- Không còn reference tới legacy package (`ledger`, `persistence`, `auth`, `config`, `observability`).
- Balance/reporting không lệch qua các flow smoke chính.

## Rollback
1. Freeze write traffic.
2. Rollback app version về release trước.
3. Restore DB snapshot.
4. Chạy smoke test release cũ.
5. Mở traffic.
