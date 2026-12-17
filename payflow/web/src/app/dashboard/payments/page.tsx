"use client";

import { PaymentsList } from "@/components/payment-views";
import { PageHeader } from "@/components/ui/primitives";

export default function PaymentsPage() {
  return (
    <>
      <PageHeader title="Payments" description="Every payment created with your API keys." />
      <PaymentsList />
    </>
  );
}
