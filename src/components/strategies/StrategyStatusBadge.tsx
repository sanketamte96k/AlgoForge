import type { StrategyLifecycleStatus } from '../../types/strategy'

interface StrategyStatusBadgeProps {
  status: StrategyLifecycleStatus
}

const STATUS_STYLE_MAP: Record<StrategyLifecycleStatus, string> = {
  Development: 'border-[#2c3543] bg-[#181d26] text-slate-300',
  Backtesting: 'border-sky-500/30 bg-sky-500/10 text-sky-300',
  Validation: 'border-amber-500/30 bg-amber-500/10 text-amber-300',
  'Paper Trading': 'border-[#9fe870]/35 bg-[#9fe870]/12 text-[#9fe870]',
  Approved: 'border-[#22c55e]/35 bg-[#22c55e]/12 text-[#4ade80]',
  Live: 'border-[#ef4444]/40 bg-[#ef4444]/15 text-[#f87171]',
  Paused: 'border-slate-600/40 bg-slate-700/20 text-slate-400',
  Retired: 'border-[#252c38] bg-[#11151b] text-slate-500',
}

export function StrategyStatusBadge({ status }: StrategyStatusBadgeProps) {
  const displayLabel =
    status === 'Live'
      ? 'Live (Demo)'
      : status === 'Approved'
        ? 'Approved (Demo)'
        : status

  return (
    <span
      className={`inline-flex items-center gap-1.5 rounded border px-2 py-0.5 text-[11px] font-medium whitespace-nowrap ${STATUS_STYLE_MAP[status]}`}
    >
      <span
        className={`h-1.5 w-1.5 rounded-full ${
          status === 'Live'
            ? 'bg-[#ef4444]'
            : status === 'Paper Trading'
              ? 'bg-[#9fe870]'
              : status === 'Approved'
                ? 'bg-[#22c55e]'
                : status === 'Validation'
                  ? 'bg-amber-400'
                  : status === 'Backtesting'
                    ? 'bg-sky-400'
                    : 'bg-slate-400'
        }`}
        aria-hidden="true"
      />
      {displayLabel}
    </span>
  )
}
