"use client";

import { TransactionsList } from "@/components/payment-views";
import { PageHeader } from "@/components/ui/primitives";

export default function TransactionsPage() {
  return (
    <>
      <PageHeader title="Transactions" description="Every attempt customers made to pay, including failed and pending ones." />
      <TransactionsList />
    </>
  );
}
