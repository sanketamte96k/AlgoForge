import { AlertCircle, CheckCircle2, XCircle } from 'lucide-react'
import type { ValidationResultStatus } from '../../types/validation'

interface ValidationStatusBadgeProps {
  status: ValidationResultStatus
}

const BADGE_CLASSES: Record<ValidationResultStatus, string> = {
  PASS: 'border-[#22c55e]/35 bg-[#22c55e]/12 text-[#4ade80]',
  FAIL: 'border-[#ef4444]/35 bg-[#ef4444]/12 text-[#f87171]',
  INCOMPLETE: 'border-amber-500/35 bg-amber-500/12 text-amber-300',
}

export function ValidationStatusBadge({ status }: ValidationStatusBadgeProps) {
  return (
    <span
      className={`inline-flex items-center gap-1.5 rounded border px-2 py-0.5 text-[11px] font-semibold tracking-wide ${BADGE_CLASSES[status]}`}
    >
      {status === 'PASS' ? (
        <CheckCircle2 className="h-3 w-3" aria-hidden="true" />
      ) : status === 'FAIL' ? (
        <XCircle className="h-3 w-3" aria-hidden="true" />
      ) : (
        <AlertCircle className="h-3 w-3" aria-hidden="true" />
      )}
      {status}
    </span>
  )
}
