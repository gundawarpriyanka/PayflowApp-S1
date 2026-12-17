"use client";

import { Area, AreaChart, CartesianGrid, Cell, Pie, PieChart, ResponsiveContainer, Tooltip, XAxis, YAxis } from "recharts";
import clsx from "clsx";
import { formatINR, formatINRCompact, formatNumber, formatPeriod } from "@/lib/format";
import type { Granularity } from "@/lib/types";
import { statusLabel, toneFor, type Tone } from "./ui/badge";

const TONE_HEX: Record<Tone, string> = {
  green: "#10b981",
  red: "#f43f5e",
  amber: "#f59e0b",
  gray: "#94a3b8",
  blue: "#0ea5e9",
  violet: "#635bff",
};

export function toneHex(status: string) {
  return TONE_HEX[toneFor(status)];
}

interface RevenuePoint {
  period: string;
  volume: number;
  count: number;
}

export function RevenueChart({ data, granularity }: { data: RevenuePoint[]; granularity: Granularity }) {
  return (
    <div className="h-72 w-full" role="img" aria-label="Successful payment volume over time">
      <ResponsiveContainer width="100%" height="100%">
        <AreaChart data={data} margin={{ top: 8, right: 8, left: 0, bottom: 0 }}>
          <defs>
            <linearGradient id="pf-volume" x1="0" y1="0" x2="0" y2="1">
              <stop offset="0%" stopColor="#635bff" stopOpacity={0.22} />
              <stop offset="100%" stopColor="#635bff" stopOpacity={0} />
            </linearGradient>
          </defs>
          <CartesianGrid vertical={false} stroke="#eef2f7" />
          <XAxis
            dataKey="period"
            tickFormatter={(p: string) => formatPeriod(p, granularity)}
            tick={{ fontSize: 12, fill: "#64748b" }}
            tickLine={false}
            axisLine={{ stroke: "#e2e8f0" }}
            minTickGap={24}
          />
          <YAxis
            tickFormatter={(v: number) => formatINRCompact(v)}
            tick={{ fontSize: 12, fill: "#64748b" }}
            tickLine={false}
            axisLine={false}
            width={64}
          />
          <Tooltip
            cursor={{ stroke: "#c7d2fe", strokeWidth: 1 }}
            content={({ active, payload }) => {
              if (!active || !payload?.length) return null;
              const p = payload[0].payload as RevenuePoint;
              return (
                <div className="rounded-lg border border-slate-200 bg-white px-3 py-2 text-xs shadow-pop">
                  <p className="font-medium text-slate-500">{formatPeriod(p.period, granularity)}</p>
                  <p className="mt-0.5 text-sm font-semibold text-ink tabular">{formatINR(p.volume)}</p>
                  <p className="text-slate-500 tabular">{formatNumber(p.count)} payments</p>
                </div>
              );
            }}
          />
          <Area
            type="monotone"
            dataKey="volume"
            stroke="#635bff"
            strokeWidth={2}
            fill="url(#pf-volume)"
            activeDot={{ r: 4, stroke: "#fff", strokeWidth: 2, fill: "#635bff" }}
            animationDuration={400}
          />
        </AreaChart>
      </ResponsiveContainer>
    </div>
  );
}

export interface DonutSlice {
  key: string;
  label?: string;
  value: number;
  sub?: string;
}

/** Donut + legend list. Identity is always in the text legend, never color alone. */
export function StatusDonut({ slices, centerLabel }: { slices: DonutSlice[]; centerLabel: string }) {
  const total = slices.reduce((s, x) => s + x.value, 0);
  const visible = slices.filter((s) => s.value > 0);
  return (
    <div className="flex flex-col items-center gap-6 sm:flex-row">
      <div className="relative size-44 shrink-0">
        <ResponsiveContainer width="100%" height="100%">
          <PieChart>
            <Pie
              data={visible.length ? visible : [{ key: "none", value: 1 }]}
              dataKey="value"
              nameKey="key"
              innerRadius="68%"
              outerRadius="100%"
              paddingAngle={visible.length > 1 ? 2 : 0}
              stroke="#fff"
              strokeWidth={2}
              isAnimationActive={false}
            >
              {(visible.length ? visible : [{ key: "none" }]).map((s) => (
                <Cell key={s.key} fill={s.key === "none" ? "#e2e8f0" : toneHex(s.key)} />
              ))}
            </Pie>
            {visible.length > 0 && (
              <Tooltip
                content={({ active, payload }) => {
                  if (!active || !payload?.length) return null;
                  const s = payload[0].payload as DonutSlice;
                  return (
                    <div className="rounded-lg border border-slate-200 bg-white px-3 py-2 text-xs shadow-pop">
                      <p className="font-medium text-ink">{s.label ?? statusLabel(s.key)}</p>
                      <p className="text-slate-500 tabular">{formatNumber(s.value)}</p>
                    </div>
                  );
                }}
              />
            )}
          </PieChart>
        </ResponsiveContainer>
        <div className="pointer-events-none absolute inset-0 flex flex-col items-center justify-center">
          <span className="text-2xl font-semibold text-ink tabular">{formatNumber(total)}</span>
          <span className="text-xs text-slate-500">{centerLabel}</span>
        </div>
      </div>
      <ul className="w-full space-y-2 text-sm">
        {slices.map((s) => (
          <li key={s.key} className="flex items-center gap-3">
            <span className="size-2.5 shrink-0 rounded-full" style={{ background: toneHex(s.key) }} aria-hidden />
            <span className="flex-1 text-slate-600">{s.label ?? statusLabel(s.key)}</span>
            {s.sub && <span className="text-xs text-slate-400 tabular">{s.sub}</span>}
            <span className="w-12 text-right font-medium text-ink tabular">{formatNumber(s.value)}</span>
          </li>
        ))}
      </ul>
    </div>
  );
}

/** Horizontal labelled bars: good for small categorical counts (risk levels, decisions, reason codes). */
export function BarList({
  items,
  colorBy = "status",
  className,
}: {
  items: { key: string; label?: string; value: number }[];
  colorBy?: "status" | "brand";
  className?: string;
}) {
  const max = Math.max(1, ...items.map((i) => i.value));
  if (!items.length) return <p className="py-6 text-center text-sm text-slate-400">No data yet</p>;
  return (
    <ul className={clsx("space-y-3", className)}>
      {items.map((i) => (
        <li key={i.key}>
          <div className="mb-1 flex items-center justify-between text-sm">
            <span className="truncate text-slate-600">{i.label ?? statusLabel(i.key)}</span>
            <span className="font-medium text-ink tabular">{formatNumber(i.value)}</span>
          </div>
          <div className="h-2 overflow-hidden rounded-full bg-slate-100">
            <div
              className="h-full rounded-full"
              style={{
                width: `${(i.value / max) * 100}%`,
                background: colorBy === "brand" ? "#635bff" : toneHex(i.key),
              }}
            />
          </div>
        </li>
      ))}
    </ul>
  );
}
