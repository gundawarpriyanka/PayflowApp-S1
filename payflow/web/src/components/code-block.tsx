import clsx from "clsx";
import { CopyButton } from "./ui/misc";

export function CodeBlock({
  code,
  title,
  language,
  className,
  dark = true,
}: {
  code: string;
  title?: string;
  language?: string;
  className?: string;
  dark?: boolean;
}) {
  return (
    <div
      className={clsx(
        "overflow-hidden rounded-xl border",
        dark ? "border-slate-800 bg-[#0b1a2e]" : "border-slate-200 bg-slate-50",
        className,
      )}
    >
      {(title || language) && (
        <div
          className={clsx(
            "flex items-center justify-between gap-3 border-b px-4 py-2",
            dark ? "border-white/10 text-slate-400" : "border-slate-200 text-slate-500",
          )}
        >
          <span className="text-xs font-medium">{title ?? language}</span>
          <CopyButton value={code} className={dark ? "border-white/10 bg-white/5 text-slate-300 hover:text-white" : undefined} />
        </div>
      )}
      <pre className={clsx("overflow-x-auto p-4 text-[13px] leading-relaxed", dark ? "text-slate-200" : "text-slate-800")}>
        <code className="font-mono">{code}</code>
      </pre>
    </div>
  );
}
