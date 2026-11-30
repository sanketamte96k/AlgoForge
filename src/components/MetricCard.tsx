import type { ReactNode } from 'react'

interface MetricCardProps {
  label: string
  value: string
  delta?: string
  deltaTone?: 'profit' | 'loss' | 'neutral'
  sublabel?: string
  icon?: ReactNode
}

const DELTA_STYLES: Record<'profit' | 'loss' | 'neutral', string> = {
  profit: 'border-[#22c55e]/25 bg-[#22c55e]/10 text-[#4ade80]',
  loss: 'border-[#ef4444]/25 bg-[#ef4444]/10 text-[#f87171]',
  neutral: 'border-[#252c38] bg-[#181d26] text-slate-300',
}

export function MetricCard({
  label,
  value,
  delta,
  deltaTone = 'neutral',
  sublabel,
  icon,
}: MetricCardProps) {
  return (
    <article className="rounded-xl border border-[#252c38] bg-[#13171e] px-3.5 py-3 transition-colors hover:border-[#323c4c]">
      <div className="flex items-start justify-between gap-2.5">
        <span className="text-[11px] font-medium uppercase tracking-wider text-slate-400">
          {label}
        </span>
        {icon && (
          <span className="flex h-6 w-6 shrink-0 items-center justify-center rounded-md border border-[#252c38] bg-[#181d26] text-slate-300">
            {icon}
          </span>
        )}
      </div>

      <div className="mt-2 flex items-baseline justify-between gap-2">
        <span className="tabular-nums text-xl font-semibold tracking-tight text-slate-100 sm:text-[22px]">
          {value}
        </span>
        {delta && (
          <span
            className={`tabular-nums inline-flex shrink-0 items-center rounded border px-1.5 py-0.5 text-[11px] font-medium ${DELTA_STYLES[deltaTone]}`}
          >
            {delta}
          </span>
        )}
      </div>

      {sublabel && (
        <p className="mt-1.5 truncate text-[11px] text-slate-500">{sublabel}</p>
      )}
    </article>
  )
}
