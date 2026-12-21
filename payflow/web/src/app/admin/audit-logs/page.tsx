"use client";

import { AuditLogTable } from "@/components/audit-log-ui";
import { Card, PageHeader } from "@/components/ui/primitives";

export default function AuditLogsPage() {
  return (
    <>
      <PageHeader title="Audit logs" description="Security-relevant events across PayFlow: sign-ins, key changes, webhook changes and merchant status changes." />
      <Card>
        <AuditLogTable />
      </Card>
    </>
  );
}
