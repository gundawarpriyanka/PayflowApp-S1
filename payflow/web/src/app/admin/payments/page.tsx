"use client";

import { useState } from "react";
import { PaymentsList, TransactionsList } from "@/components/payment-views";
import { PageHeader } from "@/components/ui/primitives";
import { Tabs } from "@/components/ui/tabs";

export default function AdminPaymentsPage() {
  const [tab, setTab] = useState<"payments" | "transactions">("payments");
  return (
    <>
      <PageHeader title="Payments" description="Every payment across all merchants." />
      <Tabs
        value={tab}
        onChange={setTab}
        items={[
          { value: "payments", label: "Payments" },
          { value: "transactions", label: "Transactions" },
        ]}
      />
      {tab === "payments" ? <PaymentsList admin /> : <TransactionsList admin />}
    </>
  );
}
