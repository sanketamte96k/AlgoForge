import type { IndicatorTone } from '../types/trading'

interface StatusIndicatorProps {
  label: string
  value: string
  tone?: IndicatorTone
  pulse?: boolean
  compact?: boolean
}

const TONE_CLASSES: Record<
  IndicatorTone,
  { dot: string; text: string; wrapper: string }
> = {
  neutral: {
    dot: 'bg-slate-500',
    text: 'text-slate-300',
    wrapper: 'border-[#252c38] bg-[#13171e]',
  },
  success: {
    dot: 'bg-[#22c55e]',
    text: 'text-[#4ade80]',
    wrapper: 'border-[#22c55e]/25 bg-[#22c55e]/10',
  },
  warning: {
    dot: 'bg-amber-400',
    text: 'text-amber-300',
    wrapper: 'border-amber-500/25 bg-amber-500/10',
  },
  danger: {
    dot: 'bg-[#ef4444]',
    text: 'text-[#f87171]',
    wrapper: 'border-[#ef4444]/30 bg-[#ef4444]/10',
  },
  accent: {
    dot: 'bg-[#9fe870]',
    text: 'text-[#9fe870]',
    wrapper: 'border-[#9fe870]/25 bg-[#9fe870]/10',
  },
}

export function StatusIndicator({
  label,
  value,
  tone = 'neutral',
  pulse = false,
  compact = false,
}: StatusIndicatorProps) {
  const styles = TONE_CLASSES[tone]

  return (
    <div
      className={`inline-flex items-center gap-2 rounded-md border px-2.5 py-1 text-xs ${styles.wrapper}`}
      title={`${label}: ${value}`}
    >
      <span className="relative flex h-2 w-2 shrink-0">
        {pulse && (
          <span
            className={`absolute inline-flex h-full w-full animate-ping rounded-full opacity-60 ${styles.dot}`}
          />
        )}
        <span className={`relative inline-flex h-2 w-2 rounded-full ${styles.dot}`} />
      </span>
      {!compact && <span className="text-slate-400">{label}:</span>}
      <span className={`font-medium ${styles.text}`}>{value}</span>
    </div>
  )
}
