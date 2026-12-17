"use client";

import { useParams } from "next/navigation";
import { PaymentDetail } from "@/components/payment-views";

export default function AdminPaymentDetailPage() {
  const { id } = useParams<{ id: string }>();
  return <PaymentDetail key={id} paymentId={id} admin />;
}
