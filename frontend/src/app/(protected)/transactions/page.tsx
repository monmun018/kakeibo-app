import { Suspense } from "react";
import { TransactionsScreen, TransactionsSkeleton } from "../../../features/transactions";

export default function TransactionsPage() {
  return (
    <Suspense fallback={<TransactionsSkeleton />}>
      <TransactionsScreen />
    </Suspense>
  );
}
