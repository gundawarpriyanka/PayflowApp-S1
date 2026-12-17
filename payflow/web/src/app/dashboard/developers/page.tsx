"use client";

import Link from "next/link";
import { useState } from "react";
import { AlertTriangle, Plus, Trash2, Webhook } from "lucide-react";
import { apiDelete, apiPost, safeHttpUrl, toApiError } from "@/lib/api";
import { useApi } from "@/lib/hooks";
import { formatDateTime } from "@/lib/format";
import type { ApiKey, CreatedSecretKey, CreatedWebhookEndpoint, DataList, WebhookEndpoint } from "@/lib/types";
import { useCanWrite } from "@/components/app-shell";
import { StatusBadge } from "@/components/ui/badge";
import { DataTable } from "@/components/ui/data-table";
import { Modal } from "@/components/ui/modal";
import { CopyButton, ErrorState, InlineError } from "@/components/ui/misc";
import { Button, Card, CardHeader, Field, Input, Mono, PageHeader, Skeleton } from "@/components/ui/primitives";
import { useToast } from "@/components/ui/toast";

export default function DevelopersPage() {
  return (
    <>
      <PageHeader
        title="Developers"
        description={
          <>
            API keys and webhooks for your integration. New here? Read the{" "}
            <Link href="/docs" className="font-medium text-brand-600 hover:text-brand-700">
              integration guide
            </Link>
            .
          </>
        }
      />
      <div className="space-y-6">
        <ApiKeys />
        <Webhooks />
      </div>
    </>
  );
}

/** Shown exactly once after creating a secret key or a webhook endpoint. */
function SecretReveal({
  open,
  title,
  label,
  secret,
  warning,
  onClose,
}: {
  open: boolean;
  title: string;
  label: string;
  secret: string;
  warning: string;
  onClose: () => void;
}) {
  const [acknowledged, setAcknowledged] = useState(false);
  return (
    <Modal
      open={open}
      onClose={onClose}
      dismissible={false}
      title={title}
      footer={
        <Button
          disabled={!acknowledged}
          onClick={() => {
            setAcknowledged(false);
            onClose();
          }}
        >
          Done
        </Button>
      }
    >
      <div className="space-y-4">
        <div className="flex gap-3 rounded-lg border border-amber-200 bg-amber-50 p-3 text-sm text-amber-900">
          <AlertTriangle className="mt-0.5 size-4 shrink-0" />
          <p>{warning}</p>
        </div>
        <div>
          <p className="mb-1.5 text-sm font-medium text-slate-700">{label}</p>
          <div className="flex items-center gap-2 rounded-lg border border-slate-300 bg-slate-50 p-2 pl-3">
            <code className="min-w-0 flex-1 font-mono text-sm break-all text-ink select-all">{secret}</code>
            <CopyButton value={secret} />
          </div>
        </div>
        <label className="flex items-center gap-2 text-sm text-slate-600">
          <input
            type="checkbox"
            checked={acknowledged}
            onChange={(e) => setAcknowledged(e.target.checked)}
            className="size-4 rounded border-slate-300 accent-brand-500"
          />
          I&apos;ve stored this somewhere safe
        </label>
      </div>
    </Modal>
  );
}

function ApiKeys() {
  const toast = useToast();
  const canWrite = useCanWrite();
  const keys = useApi<DataList<ApiKey>>("/api/v1/api-keys");
  const [creating, setCreating] = useState(false);
  const [created, setCreated] = useState<CreatedSecretKey | null>(null);
  const [revoking, setRevoking] = useState<ApiKey | null>(null);
  const [revokeBusy, setRevokeBusy] = useState(false);

  const all = keys.data?.data ?? [];
  const publishable = all.find((k) => k.type === "PUBLISHABLE" && k.status === "ACTIVE");
  const secrets = all.filter((k) => k.type === "SECRET");

  async function createKey() {
    setCreating(true);
    try {
      const k = await apiPost<CreatedSecretKey>("/api/v1/api-keys", { type: "SECRET" });
      setCreated(k);
      keys.reload();
    } catch (e) {
      toast.error("Couldn't create a secret key", toApiError(e).detail);
    } finally {
      setCreating(false);
    }
  }

  async function revoke() {
    if (!revoking) return;
    setRevokeBusy(true);
    try {
      await apiPost<ApiKey>(`/api/v1/api-keys/${encodeURIComponent(revoking.key_id)}/revoke`);
      toast.success("Key revoked", "Requests using it are now rejected.");
      setRevoking(null);
      keys.reload();
    } catch (e) {
      toast.error("Couldn't revoke the key", toApiError(e).detail);
    } finally {
      setRevokeBusy(false);
    }
  }

  return (
    <Card>
      <CardHeader
        title="API keys"
        description="Use the secret key on your server to create payments. Never put it in browser or mobile code."
        action={
          <Button onClick={createKey} loading={creating} disabled={!canWrite}>
            <Plus className="size-4" /> Create secret key
          </Button>
        }
      />
      {keys.error && !keys.data ? (
        <ErrorState error={keys.error} onRetry={keys.reload} />
      ) : (
        <>
          <div className="border-b border-slate-100 px-5 py-4">
            <p className="text-sm font-medium text-ink">Publishable key</p>
            <p className="text-xs text-slate-500">Identifies your account. Safe to share.</p>
            {!keys.data ? (
              <Skeleton className="mt-3 h-9 w-full max-w-lg" />
            ) : publishable ? (
              <div className="mt-3 flex max-w-xl items-center gap-2 rounded-lg border border-slate-200 bg-slate-50 p-1.5 pl-3">
                <code className="min-w-0 flex-1 truncate font-mono text-sm text-ink">{publishable.display}</code>
                <CopyButton value={publishable.display} />
              </div>
            ) : (
              <p className="mt-3 text-sm text-slate-400">Created automatically when your email is verified.</p>
            )}
          </div>
          <DataTable
            rows={keys.data ? secrets : undefined}
            columns={[
              { header: "Secret key", cell: (k) => <Mono className="text-ink">{k.display}</Mono> },
              { header: "Status", cell: (k) => <StatusBadge status={k.status} /> },
              { header: "Created", cell: (k) => <span className="text-slate-500">{formatDateTime(k.created_at)}</span>, hideOnMobile: true },
              {
                header: "Last used",
                cell: (k) => <span className="text-slate-500">{k.last_used_at ? formatDateTime(k.last_used_at) : "Never"}</span>,
                hideOnMobile: true,
              },
              {
                header: "",
                align: "right",
                cell: (k) =>
                  k.status === "ACTIVE" ? (
                    <Button variant="ghost" size="sm" className="text-rose-600 hover:bg-rose-50 hover:text-rose-700" onClick={() => setRevoking(k)} disabled={!canWrite}>
                      Revoke
                    </Button>
                  ) : (
                    <span className="text-xs text-slate-400">Revoked {formatDateTime(k.revoked_at)}</span>
                  ),
              },
            ]}
            rowKey={(k) => k.key_id}
            loading={keys.loading}
            emptyTitle="No secret keys yet"
            emptyDescription="Create a secret key to start calling the PayFlow API from your server."
          />
        </>
      )}

      <SecretReveal
        open={!!created}
        title="Your new secret key"
        label="Secret key"
        secret={created?.secret ?? ""}
        warning={created?.warning ?? "Store this key now. It will not be shown again."}
        onClose={() => setCreated(null)}
      />

      <Modal
        open={!!revoking}
        onClose={() => setRevoking(null)}
        title="Revoke this secret key?"
        description={
          <>
            Any server using <span className="font-mono text-ink">{revoking?.display}</span> will immediately get 401 errors. This
            can&apos;t be undone. To rotate a key, create a new one first, deploy it, then revoke the old one.
          </>
        }
        size="sm"
        footer={
          <>
            <Button variant="secondary" onClick={() => setRevoking(null)}>
              Keep key
            </Button>
            <Button variant="danger" loading={revokeBusy} onClick={revoke}>
              Revoke key
            </Button>
          </>
        }
      />
    </Card>
  );
}

function Webhooks() {
  const toast = useToast();
  const canWrite = useCanWrite();
  const hooks = useApi<DataList<WebhookEndpoint>>("/api/v1/webhook-endpoints");
  const [adding, setAdding] = useState(false);
  const [url, setUrl] = useState("");
  const [error, setError] = useState<string | null>(null);
  const [saving, setSaving] = useState(false);
  const [created, setCreated] = useState<CreatedWebhookEndpoint | null>(null);
  const [deleting, setDeleting] = useState<WebhookEndpoint | null>(null);
  const [deleteBusy, setDeleteBusy] = useState(false);

  async function add(e: React.FormEvent) {
    e.preventDefault();
    if (!safeHttpUrl(url.trim())) return setError("Enter a full http(s) URL, like https://shop.example.com/api/webhooks/payflow.");
    setSaving(true);
    setError(null);
    try {
      const ep = await apiPost<CreatedWebhookEndpoint>("/api/v1/webhook-endpoints", { url: url.trim() });
      setAdding(false);
      setUrl("");
      setCreated(ep);
      hooks.reload();
    } catch (err) {
      setError(toApiError(err).detail);
    } finally {
      setSaving(false);
    }
  }

  async function remove() {
    if (!deleting) return;
    setDeleteBusy(true);
    try {
      await apiDelete(`/api/v1/webhook-endpoints/${encodeURIComponent(deleting.id)}`);
      toast.success("Endpoint deleted");
      setDeleting(null);
      hooks.reload();
    } catch (e) {
      toast.error("Couldn't delete the endpoint", toApiError(e).detail);
    } finally {
      setDeleteBusy(false);
    }
  }

  return (
    <Card>
      <CardHeader
        title="Webhooks"
        description="PayFlow sends signed events to these URLs when a payment succeeds, fails, is pending or is cancelled."
        action={
          <Button variant="secondary" onClick={() => setAdding(true)} disabled={!canWrite}>
            <Plus className="size-4" /> Add endpoint
          </Button>
        }
      />
      <DataTable
        rows={hooks.data?.data}
        columns={[
          {
            header: "Endpoint URL",
            cell: (h) => (
              <span className="flex items-center gap-2">
                <Webhook className="size-4 text-slate-400" />
                <Mono className="text-ink">{h.url}</Mono>
              </span>
            ),
          },
          { header: "Status", cell: (h) => <StatusBadge status={h.status} /> },
          { header: "Created", cell: (h) => <span className="text-slate-500">{formatDateTime(h.created_at)}</span>, hideOnMobile: true },
          {
            header: "",
            align: "right",
            cell: (h) => (
              <Button variant="ghost" size="sm" onClick={() => setDeleting(h)} aria-label={`Delete ${h.url}`} disabled={!canWrite}>
                <Trash2 className="size-4" />
              </Button>
            ),
          },
        ]}
        rowKey={(h) => h.id}
        loading={hooks.loading}
        error={hooks.error}
        onRetry={hooks.reload}
        emptyTitle="No webhook endpoints"
        emptyDescription="Add an endpoint so your server hears about payment results even if the customer closes their browser."
      />

      <Modal
        open={adding}
        onClose={() => setAdding(false)}
        title="Add a webhook endpoint"
        description="We'll POST JSON events here, signed with a secret you'll see once."
        size="sm"
      >
        <form onSubmit={add} className="space-y-4">
          <Field label="Endpoint URL" htmlFor="wh-url">
            <Input
              id="wh-url"
              type="url"
              placeholder="https://shop.example.com/api/webhooks/payflow"
              value={url}
              onChange={(e) => {
                setUrl(e.target.value);
                setError(null);
              }}
            />
          </Field>
          <InlineError message={error} />
          <div className="flex flex-col-reverse gap-2 sm:flex-row sm:justify-end">
            <Button variant="secondary" onClick={() => setAdding(false)}>
              Cancel
            </Button>
            <Button type="submit" loading={saving} disabled={!url}>
              Add endpoint
            </Button>
          </div>
        </form>
      </Modal>

      <SecretReveal
        open={!!created}
        title="Endpoint added"
        label={`Signing secret for ${created?.url ?? ""}`}
        secret={created?.signing_secret ?? ""}
        warning="Copy this signing secret into your server's configuration now. It won't be shown again. Use it to verify the PayFlow-Signature header."
        onClose={() => setCreated(null)}
      />

      <Modal
        open={!!deleting}
        onClose={() => setDeleting(null)}
        title="Delete this endpoint?"
        description={
          <>
            PayFlow will stop sending events to <span className="font-mono break-all text-ink">{deleting?.url}</span>.
          </>
        }
        size="sm"
        footer={
          <>
            <Button variant="secondary" onClick={() => setDeleting(null)}>
              Keep endpoint
            </Button>
            <Button variant="danger" loading={deleteBusy} onClick={remove}>
              Delete endpoint
            </Button>
          </>
        }
      />
    </Card>
  );
}

