"use client";

import Link from "next/link";
import { useState } from "react";
import { Bot, CircleCheck, CircleX, Cpu, ShieldCheck, Timer, TriangleAlert } from "lucide-react";
import { apiPost, qs, toApiError } from "@/lib/api";
import { useApi, useDebounced } from "@/lib/hooks";
import { formatDateTime, formatINR, formatMethod, formatNumber, humanize } from "@/lib/format";
import type { AdminFraudStats, FraudAssessment, Paged } from "@/lib/types";
import { BarList } from "@/components/charts";
import { KpiCard, KpiGrid } from "@/components/kpi";
import { FilterBar, RiskMeter, StatusSelect } from "@/components/payments-ui";
import { StatusBadge } from "@/components/ui/badge";
import { DataTable } from "@/components/ui/data-table";
import { Modal } from "@/components/ui/modal";
import { ErrorState, InlineError, Pagination, TableSkeleton } from "@/components/ui/misc";
import { Button, Card, CardHeader, EmptyState, Field, Input, KeyValue, Mono, PageHeader, Skeleton, Textarea } from "@/components/ui/primitives";
import { Tabs } from "@/components/ui/tabs";
import { useToast } from "@/components/ui/toast";

type Tab = "queue" | "assessments" | "ai";

export default function FraudPage() {
  const [tab, setTab] = useState<Tab>("queue");
  const stats = useApi<AdminFraudStats>("/api/v1/admin/fraud/stats");
  const [detailId, setDetailId] = useState<string | null>(null);
  const [reviewing, setReviewing] = useState<{ a: FraudAssessment; action: "APPROVE" | "REJECT" } | null>(null);
  const [version, setVersion] = useState(0);

  return (
    <>
      <PageHeader
        title="Fraud review"
        description="Payments scored REVIEW are paid but their funds are held. Approve to release them to the merchant, reject to reverse them."
      />
      <Tabs
        value={tab}
        onChange={setTab}
        items={[
          { value: "queue", label: "Review queue", count: stats.data?.pending_reviews },
          { value: "assessments", label: "All assessments" },
          { value: "ai", label: "AI analytics" },
        ]}
      />

      {tab === "queue" && (
        <ReviewQueue key={version} onReview={(a, action) => setReviewing({ a, action })} onOpen={setDetailId} />
      )}
      {tab === "assessments" && <Assessments key={version} onOpen={setDetailId} />}
      {tab === "ai" && <AiAnalytics stats={stats} />}

      {detailId && (
        <AssessmentDetail
          id={detailId}
          onClose={() => setDetailId(null)}
          onReview={(a, action) => {
            setDetailId(null);
            setReviewing({ a, action });
          }}
        />
      )}
      {reviewing && (
        <ReviewDialog
          assessment={reviewing.a}
          action={reviewing.action}
          onClose={() => setReviewing(null)}
          onDone={() => {
            setReviewing(null);
            setVersion((v) => v + 1);
            stats.reload();
          }}
        />
      )}
    </>
  );
}

function ReasonCodes({ codes }: { codes: string[] | null | undefined }) {
  if (!codes?.length) return <span className="text-xs text-slate-400">No rules triggered</span>;
  return (
    <span className="flex flex-wrap gap-1">
      {codes.map((c) => (
        <span key={c} className="rounded-md bg-slate-100 px-1.5 py-0.5 font-mono text-[11px] text-slate-700">
          {c}
        </span>
      ))}
    </span>
  );
}

function ReviewQueue({ onReview, onOpen }: { onReview: (a: FraudAssessment, action: "APPROVE" | "REJECT") => void; onOpen: (id: string) => void }) {
  const res = useApi<Paged<FraudAssessment>>("/api/v1/admin/fraud/assessments?review_status=PENDING&size=50");
  const rows = res.data?.data;
  if (res.error && !rows) return <Card><ErrorState error={res.error} onRetry={res.reload} /></Card>;
  if (!rows)
    return (
      <div className="space-y-3">
        <Skeleton className="h-36" />
        <Skeleton className="h-36" />
      </div>
    );
  if (!rows.length)
    return (
      <Card>
        <EmptyState icon={ShieldCheck} title="The review queue is clear" description="Payments that need a human decision will appear here." />
      </Card>
    );
  return (
    <div className="space-y-3">
      {rows.map((a) => (
        <Card key={a.assessment_id} className="p-5">
          <div className="flex flex-col gap-5 md:flex-row">
            <div className="min-w-0 flex-1">
              <div className="flex flex-wrap items-center gap-2">
                <span className="text-xl font-semibold text-ink tabular">{formatINR(a.amount)}</span>
                <StatusBadge status={a.risk_level} />
                <StatusBadge status={a.decision} />
                {a.ai_status && a.ai_status !== "OK" && <StatusBadge status={a.ai_status} />}
              </div>
              <p className="mt-1 text-xs text-slate-500">
                <Link href={`/admin/payments/${a.payment_id}`} className="font-mono text-brand-600 hover:underline">
                  {a.payment_id}
                </Link>{" "}
                · <Link href={`/admin/merchants/${a.merchant_id}`} className="font-mono hover:underline">{a.merchant_id}</Link> ·{" "}
                {formatMethod(a.payment_method)} · {formatDateTime(a.created_at)}
              </p>
              <div className="mt-3">
                <ReasonCodes codes={a.reason_codes} />
              </div>
              {a.explanation && (
                <p className="mt-3 flex gap-2 rounded-lg bg-slate-50 p-3 text-sm text-slate-600">
                  <Bot className="mt-0.5 size-4 shrink-0 text-brand-500" />
                  {a.explanation}
                </p>
              )}
            </div>
            <div className="flex shrink-0 flex-col gap-3 md:w-56">
              <RiskMeter score={a.final_score} />
              <div className="grid grid-cols-2 gap-2">
                <Button variant="success" size="sm" onClick={() => onReview(a, "APPROVE")}>
                  <CircleCheck className="size-4" /> Approve
                </Button>
                <Button variant="danger" size="sm" onClick={() => onReview(a, "REJECT")}>
                  <CircleX className="size-4" /> Reject
                </Button>
              </div>
              <Button variant="ghost" size="sm" onClick={() => onOpen(a.assessment_id)}>
                View full assessment
              </Button>
            </div>
          </div>
        </Card>
      ))}
    </div>
  );
}

function Assessments({ onOpen }: { onOpen: (id: string) => void }) {
  const [decision, setDecision] = useState("");
  const [risk, setRisk] = useState("");
  const [review, setReview] = useState("");
  const [merchant, setMerchant] = useState("");
  const [page, setPage] = useState(0);
  const dm = useDebounced(merchant.trim());
  const res = useApi<Paged<FraudAssessment>>(
    "/api/v1/admin/fraud/assessments" + qs({ decision, risk_level: risk, review_status: review, merchant_id: dm, page, size: 20 }),
  );
  const p0 = <T,>(fn: (v: T) => void) => (v: T) => {
    fn(v);
    setPage(0);
  };
  return (
    <Card>
      <FilterBar>
        <Input value={merchant} onChange={(e) => p0(setMerchant)(e.target.value)} placeholder="Merchant ID" className="w-44" aria-label="Merchant ID" />
        <StatusSelect value={decision} onChange={p0(setDecision)} options={["ALLOW", "REVIEW", "BLOCK"]} allLabel="All decisions" label="Decision" />
        <StatusSelect value={risk} onChange={p0(setRisk)} options={["LOW", "MEDIUM", "HIGH", "UNKNOWN"]} allLabel="All risk levels" label="Risk level" />
        <StatusSelect value={review} onChange={p0(setReview)} options={["NONE", "PENDING", "APPROVED", "REJECTED"]} allLabel="All reviews" label="Review status" />
      </FilterBar>
      <DataTable
        rows={res.data?.data}
        columns={[
          { header: "Amount", cell: (a) => <span className="font-semibold text-ink tabular">{formatINR(a.amount)}</span> },
          { header: "Score", cell: (a) => <span className="tabular">{a.final_score}</span>, align: "right" },
          { header: "Risk", cell: (a) => <StatusBadge status={a.risk_level} /> },
          { header: "Decision", cell: (a) => <StatusBadge status={a.decision} /> },
          { header: "Review", cell: (a) => (a.review_status === "NONE" ? <span className="text-slate-400">—</span> : <StatusBadge status={a.review_status} />) },
          { header: "Payment", cell: (a) => <Mono className="text-slate-600">{a.payment_id}</Mono>, hideOnMobile: true },
          { header: "Provider", cell: (a) => <span className="text-slate-500">{a.provider ?? "—"}</span>, hideOnMobile: true },
          { header: "Created", cell: (a) => <span className="text-slate-500">{formatDateTime(a.created_at)}</span>, align: "right" },
        ]}
        rowKey={(a) => a.assessment_id}
        onRowClick={(a) => onOpen(a.assessment_id)}
        loading={res.loading}
        error={res.error}
        onRetry={res.reload}
        emptyTitle="No assessments match"
        emptyDescription="Every checkout attempt is assessed. Try different filters."
      />
      {res.data && res.data.total > 0 && <Pagination page={res.data.page ?? page} size={res.data.size ?? 20} total={res.data.total} onPage={setPage} />}
    </Card>
  );
}

function AiAnalytics({ stats }: { stats: ReturnType<typeof useApi<AdminFraudStats>> }) {
  const s = stats.data;
  if (stats.error && !s) return <Card><ErrorState error={stats.error} onRetry={stats.reload} /></Card>;
  const pct = s && s.total ? ((s.ai_failures / s.total) * 100).toFixed(1) : null;
  return (
    <>
      <KpiGrid className="mb-6">
        <KpiCard label="Provider" icon={Cpu} loading={!s} value={s?.provider_configured ? humanize(s.provider_configured) : "—"} hint="FRAUD_PROVIDER in use" />
        <KpiCard label="Assessments" icon={ShieldCheck} loading={!s} value={formatNumber(s?.total)} />
        <KpiCard label="AI failures" icon={TriangleAlert} tone="warn" loading={!s} value={formatNumber(s?.ai_failures)} hint={pct ? `${pct}% of assessments, fell back to rules` : undefined} />
        <KpiCard label="Avg AI latency" icon={Timer} loading={!s} value={s?.avg_ai_latency_ms != null ? `${Math.round(s.avg_ai_latency_ms)} ms` : "—"} />
      </KpiGrid>
      <div className="grid gap-6 lg:grid-cols-2">
        <Card>
          <CardHeader title="Decisions" description="Made by deterministic policy. AI alone can never block." />
          <div className="p-5">
            {!s ? <Skeleton className="h-28" /> : <BarList items={(["ALLOW", "REVIEW", "BLOCK"] as const).map((k) => ({ key: k, value: s.by_decision?.[k] ?? 0 }))} />}
          </div>
        </Card>
        <Card>
          <CardHeader title="Risk levels" description="Final score: LOW < 40 ≤ MEDIUM < 75 ≤ HIGH" />
          <div className="p-5">
            {!s ? (
              <Skeleton className="h-28" />
            ) : (
              <BarList items={(["LOW", "MEDIUM", "HIGH", "UNKNOWN"] as const).map((k) => ({ key: k, value: s.by_risk_level?.[k] ?? 0 }))} />
            )}
          </div>
        </Card>
        <Card>
          <CardHeader title="Top reason codes" />
          <div className="p-5">
            {!s ? (
              <Skeleton className="h-28" />
            ) : (
              <BarList colorBy="brand" items={(s.top_reason_codes ?? []).map((r) => ({ key: r.code, label: r.code, value: r.count }))} />
            )}
          </div>
        </Card>
        <Card>
          <CardHeader title="By provider" description="Which engine scored each assessment" />
          <div className="p-5">
            {!s ? (
              <Skeleton className="h-28" />
            ) : (
              <BarList colorBy="brand" items={Object.entries(s.by_provider ?? {}).map(([k, v]) => ({ key: k, label: humanize(k), value: v }))} />
            )}
          </div>
        </Card>
      </div>
    </>
  );
}

function AssessmentDetail({
  id,
  onClose,
  onReview,
}: {
  id: string;
  onClose: () => void;
  onReview: (a: FraudAssessment, action: "APPROVE" | "REJECT") => void;
}) {
  const res = useApi<FraudAssessment>(`/api/v1/admin/fraud/assessments/${encodeURIComponent(id)}`);
  const a = res.data;
  const pendingReview = a?.decision === "REVIEW" && a.review_status === "PENDING";
  return (
    <Modal
      open
      onClose={onClose}
      size="lg"
      title={`Assessment ${id}`}
      footer={
        pendingReview && a ? (
          <>
            <Button variant="danger" onClick={() => onReview(a, "REJECT")}>
              Reject
            </Button>
            <Button variant="success" onClick={() => onReview(a, "APPROVE")}>
              Approve
            </Button>
          </>
        ) : undefined
      }
    >
      {res.error && !a ? (
        <ErrorState error={res.error} onRetry={res.reload} compact />
      ) : !a ? (
        <TableSkeleton rows={5} cols={2} />
      ) : (
        <div className="space-y-5">
          <div className="grid gap-5 sm:grid-cols-2">
            <RiskMeter score={a.final_score} />
            <div className="flex flex-wrap content-start gap-2">
              <StatusBadge status={a.risk_level} />
              <StatusBadge status={a.decision} />
              {a.review_status !== "NONE" && <StatusBadge status={a.review_status} />}
            </div>
          </div>
          <ReasonCodes codes={a.reason_codes} />
          {a.explanation && (
            <p className="flex gap-2 rounded-lg bg-slate-50 p-3 text-sm text-slate-600">
              <Bot className="mt-0.5 size-4 shrink-0 text-brand-500" />
              {a.explanation}
            </p>
          )}
          <div className="-mx-5 rounded-lg border border-slate-100">
            <KeyValue
              items={[
                ["Payment", <Link key="p" href={`/admin/payments/${a.payment_id}`} className="font-mono text-brand-600 hover:underline">{a.payment_id}</Link>],
                ["Merchant", <Mono key="m">{a.merchant_id}</Mono>],
                ["Amount", formatINR(a.amount)],
                ["Rules score / AI score", `${a.rules_score ?? "—"} / ${a.ai_score ?? "—"}`],
                ["Provider / model", `${a.provider ?? "—"} / ${a.model ?? "—"}`],
                ["AI status", <span key="ai">{a.ai_status ?? "—"}{a.ai_latency_ms != null ? ` · ${a.ai_latency_ms} ms` : ""}</span>],
                ["Prompt version", a.prompt_version ?? "—"],
                ["Created", formatDateTime(a.created_at)],
                ...(a.reviewed_at
                  ? ([
                      ["Reviewed", `${formatDateTime(a.reviewed_at)}${a.reviewed_by ? ` by ${a.reviewed_by}` : ""}`],
                      ["Review note", a.review_note || "—"],
                    ] as [string, string][])
                  : []),
              ]}
            />
          </div>
          {a.features && (
            <div>
              <p className="mb-2 text-sm font-medium text-ink">Features sent to the model</p>
              <div className="grid gap-2 sm:grid-cols-2">
                {Object.entries(a.features).map(([k, v]) => (
                  <div key={k} className="flex justify-between gap-3 rounded-md bg-slate-50 px-3 py-2 text-xs">
                    <span className="text-slate-500">{humanize(k)}</span>
                    <span className="font-mono text-ink">{v === null ? "null" : typeof v === "object" ? JSON.stringify(v) : String(v)}</span>
                  </div>
                ))}
              </div>
            </div>
          )}
        </div>
      )}
    </Modal>
  );
}

function ReviewDialog({
  assessment,
  action,
  onClose,
  onDone,
}: {
  assessment: FraudAssessment;
  action: "APPROVE" | "REJECT";
  onClose: () => void;
  onDone: () => void;
}) {
  const toast = useToast();
  const [note, setNote] = useState("");
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const approve = action === "APPROVE";

  async function submit() {
    setSaving(true);
    setError(null);
    try {
      await apiPost<FraudAssessment>(`/api/v1/admin/fraud/assessments/${encodeURIComponent(assessment.assessment_id)}/review`, {
        action,
        note: note.trim(),
      });
      toast.success(approve ? "Payment approved" : "Payment rejected", approve ? "Held funds were released to the merchant." : "Held funds were reversed.");
      onDone();
    } catch (err) {
      setError(toApiError(err).detail);
    } finally {
      setSaving(false);
    }
  }

  return (
    <Modal
      open
      onClose={onClose}
      size="sm"
      title={approve ? "Approve this payment?" : "Reject this payment?"}
      description={
        approve
          ? `${formatINR(assessment.amount)} moves from the merchant's held balance to available.`
          : `${formatINR(assessment.amount)} is reversed out of the merchant's held balance and won't be paid out.`
      }
      footer={
        <>
          <Button variant="secondary" onClick={onClose}>
            Cancel
          </Button>
          <Button variant={approve ? "success" : "danger"} loading={saving} onClick={submit}>
            {approve ? "Approve payment" : "Reject payment"}
          </Button>
        </>
      }
    >
      <div className="space-y-3">
        <Field label="Note" htmlFor="review-note" hint="Saved with the review for the audit trail.">
          <Textarea id="review-note" rows={3} value={note} onChange={(e) => setNote(e.target.value)} placeholder={approve ? "e.g. Customer confirmed by phone" : "e.g. Card reported stolen"} />
        </Field>
        <InlineError message={error} />
      </div>
    </Modal>
  );
}
