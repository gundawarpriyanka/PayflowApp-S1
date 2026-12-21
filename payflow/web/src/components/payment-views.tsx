"use client";

import Link from "next/link";
import { useState } from "react";
import { ApiError, apiPost, qs, toApiError } from "@/lib/api";
import { useApi, useDebounced } from "@/lib/hooks";
import { formatDateTime, formatINR, formatMethod, humanize, istDayBoundary } from "@/lib/format";
import type { DataList, Paged, Payment, StatusHistoryItem, Transaction } from "@/lib/types";
import { useCanWrite } from "./app-shell";
import { DateRange, FilterBar, FraudPanel, paymentColumns, SearchInput, StatusSelect, StatusTimeline, transactionColumns } from "./payments-ui";
import { StatusBadge } from "./ui/badge";
import { DataTable } from "./ui/data-table";
import { Modal } from "./ui/modal";
import { CopyButton, ErrorState, Pagination } from "./ui/misc";
import { Button, Card, CardHeader, Input, KeyValue, Mono, PageHeader, Skeleton } from "./ui/primitives";
import { useToast } from "./ui/toast";

const PAGE_SIZE = 20;

export function PaymentsList({ admin = false, merchantId }: { admin?: boolean; merchantId?: string }) {
  const [q, setQ] = useState("");
  const [status, setStatus] = useState("");
  const [range, setRange] = useState({ from: "", to: "" });
  const [merchant, setMerchant] = useState(merchantId ?? "");
  const [page, setPage] = useState(0);
  const dq = useDebounced(q);
  const dm = useDebounced(merchant);

  const base = admin ? "/api/v1/admin/payments" : "/api/v1/payments";
  const path =
    base +
    qs({
      status,
      q: dq.trim(),
      merchant_id: admin ? dm.trim() : undefined,
      from: istDayBoundary(range.from, "start"),
      to: istDayBoundary(range.to, "end"),
      page,
      size: PAGE_SIZE,
    });
  const res = useApi<Paged<Payment>>(path);
  const reset = <T,>(fn: (v: T) => void) => (v: T) => {
    fn(v);
    setPage(0);
  };
  const filtered = !!(q || status || range.from || range.to || (admin && merchant && !merchantId));

  return (
    <Card>
      <FilterBar>
        <SearchInput value={q} onChange={reset(setQ)} placeholder="Search payment ID, order or customer" />
        {admin && !merchantId && (
          <Input value={merchant} onChange={(e) => reset(setMerchant)(e.target.value)} placeholder="Merchant ID" className="w-40" aria-label="Merchant ID" />
        )}
        <StatusSelect value={status} onChange={reset(setStatus)} />
        {!admin && <DateRange from={range.from} to={range.to} onChange={reset(setRange)} />}
        {filtered && (
          <Button
            variant="ghost"
            size="sm"
            onClick={() => {
              setQ("");
              setStatus("");
              setRange({ from: "", to: "" });
              if (!merchantId) setMerchant("");
              setPage(0);
            }}
          >
            Clear
          </Button>
        )}
      </FilterBar>
      <DataTable
        rows={res.data?.data}
        columns={paymentColumns({ showMerchant: admin && !merchantId })}
        rowKey={(p) => p.payment_id}
        rowHref={(p) => (admin ? `/admin/payments/${p.payment_id}` : `/dashboard/payments/${p.payment_id}`)}
        loading={res.loading}
        error={res.error}
        onRetry={res.reload}
        emptyTitle={filtered ? "No payments match these filters" : "No payments yet"}
        emptyDescription={filtered ? "Try a different search or clear the filters." : "Payments created through the API appear here."}
      />
      {res.data && res.data.total > 0 && <Pagination page={res.data.page ?? page} size={res.data.size ?? PAGE_SIZE} total={res.data.total} onPage={setPage} />}
    </Card>
  );
}

export function TransactionsList({ admin = false }: { admin?: boolean }) {
  const [q, setQ] = useState("");
  const [status, setStatus] = useState("");
  const [method, setMethod] = useState("");
  const [range, setRange] = useState({ from: "", to: "" });
  const [page, setPage] = useState(0);
  const dq = useDebounced(q);
  const path =
    (admin ? "/api/v1/admin/transactions" : "/api/v1/transactions") +
    qs({ status, method, q: dq.trim(), from: istDayBoundary(range.from, "start"), to: istDayBoundary(range.to, "end"), page, size: PAGE_SIZE });
  const res = useApi<Paged<Transaction>>(path);
  const reset = <T,>(fn: (v: T) => void) => (v: T) => {
    fn(v);
    setPage(0);
  };
  return (
    <Card>
      <FilterBar>
        <SearchInput value={q} onChange={reset(setQ)} placeholder="Search transaction, payment, order or customer" />
        <StatusSelect value={status} onChange={reset(setStatus)} options={["SUCCEEDED", "FAILED", "PENDING", "CANCELLED"]} />
        <StatusSelect value={method} onChange={reset(setMethod)} options={["UPI", "CARD", "NETBANKING"]} allLabel="All methods" label="Method" />
        <DateRange from={range.from} to={range.to} onChange={reset(setRange)} />
      </FilterBar>
      <DataTable
        rows={res.data?.data}
        columns={transactionColumns({ showMerchant: admin })}
        rowKey={(t) => t.txn_id}
        rowHref={(t) => (admin ? `/admin/payments/${t.payment_id}` : `/dashboard/payments/${t.payment_id}`)}
        loading={res.loading}
        error={res.error}
        onRetry={res.reload}
        emptyTitle="No transactions yet"
        emptyDescription="Each attempt a customer makes on the checkout page is recorded as a transaction."
      />
      {res.data && res.data.total > 0 && <Pagination page={res.data.page ?? page} size={res.data.size ?? PAGE_SIZE} total={res.data.total} onPage={setPage} />}
    </Card>
  );
}

export function PaymentDetail({ paymentId, admin = false }: { paymentId: string; admin?: boolean }) {
  const toast = useToast();
  const canWrite = useCanWrite();
  const id = encodeURIComponent(paymentId);
  const base = admin ? `/api/v1/admin/payments/${id}` : `/api/v1/payments/${id}`;
  const payment = useApi<Payment>(base);
  const history = useApi<DataList<StatusHistoryItem>>(`${base}/history`);
  const attempts = useApi<DataList<Transaction> | Paged<Transaction>>(
    admin ? `/api/v1/admin/transactions${qs({ q: paymentId, size: 50 })}` : `${base}/attempts`,
  );
  const [confirmCancel, setConfirmCancel] = useState(false);
  const [cancelling, setCancelling] = useState(false);
  const back = admin ? { href: "/admin/payments", label: "Payments" } : { href: "/dashboard/payments", label: "Payments" };

  if (payment.error && !payment.data) {
    return (
      <>
        <PageHeader title="Payment" back={back} />
        <Card>
          {payment.error.status === 404 ? (
            <ErrorState error={new ApiError(404, "not_found", `No payment ${paymentId} was found for this account.`)} />
          ) : (
            <ErrorState error={payment.error} onRetry={payment.reload} />
          )}
        </Card>
      </>
    );
  }

  const p = payment.data;
  const attemptRows = (attempts.data?.data ?? []).filter((t) => t.payment_id === paymentId);

  async function cancel() {
    setCancelling(true);
    try {
      await apiPost<Payment>(`/api/v1/payments/${id}/cancel`);
      toast.success("Payment cancelled");
      setConfirmCancel(false);
      payment.reload();
      history.reload();
    } catch (e) {
      toast.error("Couldn't cancel the payment", toApiError(e).detail);
    } finally {
      setCancelling(false);
    }
  }

  return (
    <>
      <PageHeader
        back={back}
        title={
          p ? (
            <span className="flex flex-wrap items-center gap-3">
              <span className="tabular">{formatINR(p.amount)}</span>
              <StatusBadge status={p.status} className="text-sm" />
            </span>
          ) : (
            <Skeleton className="h-8 w-56" />
          )
        }
        description={
          <span className="inline-flex items-center gap-2">
            <Mono>{paymentId}</Mono>
            <CopyButton value={paymentId} label="Copy ID" />
          </span>
        }
        actions={
          p && !admin && p.status === "REQUIRES_PAYMENT_METHOD" && canWrite ? (
            <Button variant="secondary" onClick={() => setConfirmCancel(true)}>
              Cancel payment
            </Button>
          ) : undefined
        }
      />

      <div className="grid gap-6 lg:grid-cols-[minmax(0,1fr)_340px]">
        <div className="space-y-6">
          <Card>
            <CardHeader title="Details" />
            {!p ? (
              <div className="space-y-3 p-5">
                {Array.from({ length: 6 }).map((_, i) => (
                  <Skeleton key={i} className="h-4 w-full" />
                ))}
              </div>
            ) : (
              <KeyValue
                items={[
                  ["Order ID", p.order_id],
                  ["Customer", p.customer_id],
                  ["Description", p.description || "—"],
                  ...(admin ? ([["Merchant", <Link key="m" href={`/admin/merchants/${p.merchant_id}`} className="font-mono text-brand-600 hover:underline">{p.merchant_id}</Link>]] as [React.ReactNode, React.ReactNode][]) : []),
                  ["Amount", <span key="a" className="tabular">{formatINR(p.amount)} {p.currency}</span>],
                  ["Payment method", formatMethod(p.payment_method)],
                  ["Created", formatDateTime(p.created_at)],
                  ["Last updated", formatDateTime(p.updated_at)],
                  ...(p.succeeded_at ? ([["Succeeded", formatDateTime(p.succeeded_at)]] as [string, string][]) : []),
                  ...(p.status === "REQUIRES_PAYMENT_METHOD" ? ([["Checkout expires", formatDateTime(p.expires_at)]] as [string, string][]) : []),
                  ...(p.failure_code
                    ? ([["Failure", <span key="f" className="text-rose-700">{humanize(p.failure_code)}{p.failure_message ? ` – ${p.failure_message}` : ""}</span>]] as [React.ReactNode, React.ReactNode][])
                    : []),
                  ...(p.cancellation_reason ? ([["Cancellation reason", humanize(p.cancellation_reason)]] as [string, string][]) : []),
                ]}
              />
            )}
          </Card>

          <Card>
            <CardHeader title="Attempts" description="Each time the customer tried to pay" />
            <DataTable
              rows={attempts.data ? attemptRows : undefined}
              columns={transactionColumns().filter((_, i) => i !== 4)}
              rowKey={(t) => t.txn_id}
              loading={attempts.loading}
              error={attempts.error}
              onRetry={attempts.reload}
              emptyTitle="No attempts yet"
              emptyDescription="The customer hasn't submitted a payment method."
            />
          </Card>
        </div>

        <div className="space-y-6">
          <Card>
            <CardHeader title="Fraud assessment" />
            {p ? <FraudPanel payment={p} /> : <Skeleton className="m-5 h-40" />}
          </Card>
          <Card>
            <CardHeader title="Timeline" />
            {history.error && !history.data ? (
              <ErrorState error={history.error} onRetry={history.reload} compact />
            ) : !history.data ? (
              <Skeleton className="m-5 h-32" />
            ) : (
              <StatusTimeline items={history.data.data} />
            )}
          </Card>
        </div>
      </div>

      <Modal
        open={confirmCancel}
        onClose={() => setConfirmCancel(false)}
        title="Cancel this payment?"
        description="The customer won't be able to pay with this checkout link any more. This can't be undone."
        size="sm"
        footer={
          <>
            <Button variant="secondary" onClick={() => setConfirmCancel(false)}>
              Keep payment
            </Button>
            <Button variant="danger" loading={cancelling} onClick={cancel}>
              Cancel payment
            </Button>
          </>
        }
      />
    </>
  );
}

