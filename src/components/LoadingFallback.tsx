interface LoadingFallbackProps {
  label?: string
  compact?: boolean
}

export function LoadingFallback({
  label = 'Loading module...',
  compact = false,
}: LoadingFallbackProps) {
  return (
    <div
      role="status"
      aria-live="polite"
      className={`flex w-full items-center justify-center rounded-xl border border-[#252c38] bg-[#13171e] text-xs text-slate-400 ${
        compact ? 'min-h-[220px]' : 'min-h-[360px]'
      }`}
    >
      <div className="flex items-center gap-2.5">
        <span
          className="h-2.5 w-2.5 animate-pulse rounded-full bg-[#9fe870]"
          aria-hidden="true"
        />
        <span className="font-mono">{label}</span>
      </div>
    </div>
  )
}
