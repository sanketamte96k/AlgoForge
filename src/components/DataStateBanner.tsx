import {
  AlertCircle,
  Ban,
  Info,
  Loader2,
  Lock,
  RefreshCw,
  ServerOff,
  WifiOff,
} from 'lucide-react'
import { Link } from 'react-router-dom'
import type { DataViewState } from '../utils/apiErrors'

interface DataStateBannerProps {
  state: DataViewState
  title: string
  message: string
  onRetry?: () => void
  ctaLabel?: string
  onCtaClick?: () => void
}

export function DataStateBanner({
  state,
  title,
  message,
  onRetry,
  ctaLabel,
  onCtaClick,
}: DataStateBannerProps) {
  if (state === 'loading') {
    return (
      <div className="flex items-center justify-center gap-2.5 rounded-xl border border-[#252c38] bg-[#13171e] p-8 text-xs text-slate-300">
        <Loader2 className="h-4 w-4 animate-spin text-[#9fe870]" aria-hidden="true" />
        <span>{message || 'Loading persisted backend records...'}</span>
      </div>
    )
  }

  const isErrorLike = state === 'error' || state === 'unavailable' || state === 'unauthorized'
  const isWarningLike =
    state === 'unauthenticated' || state === 'not_implemented' || state === 'disconnected'

  const containerClass = isErrorLike
    ? 'border-[#ef4444]/35 bg-[#ef4444]/10 text-[#fca5a5]'
    : isWarningLike
      ? 'border-amber-500/35 bg-amber-500/10 text-amber-200'
      : 'border-[#252c38] bg-[#13171e] text-slate-300'

  const Icon =
    state === 'unauthorized'
      ? Lock
      : state === 'unavailable'
        ? ServerOff
        : state === 'disconnected'
          ? WifiOff
          : state === 'not_implemented'
            ? Ban
            : isErrorLike
              ? AlertCircle
              : Info

  return (
    <div
      role={isErrorLike ? 'alert' : 'status'}
      className={`flex flex-col gap-3 rounded-xl border p-4 text-xs sm:flex-row sm:items-center sm:justify-between ${containerClass}`}
    >
      <div className="flex items-start gap-2.5">
        <Icon className="mt-0.5 h-4 w-4 shrink-0" aria-hidden="true" />
        <div>
          <p className="font-semibold">{title}</p>
          <p className="mt-0.5 leading-relaxed opacity-90">{message}</p>
        </div>
      </div>

      <div className="flex shrink-0 items-center gap-2">
        {state === 'unauthenticated' && (
          <Link
            to="/login"
            className="inline-flex items-center rounded-lg bg-[#9fe870] px-3 py-1.5 font-semibold text-[#0b0d10] hover:bg-[#b5f28d]"
          >
            Sign In
          </Link>
        )}
        {onRetry && (
          <button
            type="button"
            onClick={onRetry}
            className="inline-flex items-center gap-1.5 rounded-lg border border-current/30 bg-[#0b0d10]/60 px-3 py-1.5 font-medium hover:bg-[#0b0d10]"
          >
            <RefreshCw className="h-3.5 w-3.5" />
            Retry
          </button>
        )}
        {ctaLabel && onCtaClick && (
          <button
            type="button"
            onClick={onCtaClick}
            className="inline-flex items-center gap-1.5 rounded-lg bg-[#9fe870] px-3 py-1.5 font-semibold text-[#0b0d10] hover:bg-[#b5f28d]"
          >
            {ctaLabel}
          </button>
        )}
      </div>
    </div>
  )
}
