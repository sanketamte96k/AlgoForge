import type { OrderLifecycleState } from '../../types/orders'

interface OrderStatusBadgeProps {
  status: OrderLifecycleState
}

const ORDER_STATUS_CLASSES: Record<OrderLifecycleState, string> = {
  CREATED: 'border-[#2c3543] bg-[#181d26] text-slate-300',
  SUBMITTED: 'border-sky-500/30 bg-sky-500/10 text-sky-300',
  ACKNOWLEDGED: 'border-sky-500/35 bg-sky-500/15 text-sky-200',
  PARTIALLY_FILLED: 'border-amber-500/35 bg-amber-500/12 text-amber-300',
  FILLED: 'border-[#22c55e]/35 bg-[#22c55e]/12 text-[#4ade80]',
  REJECTED: 'border-[#ef4444]/35 bg-[#ef4444]/12 text-[#f87171]',
  CANCELLED: 'border-slate-600/40 bg-slate-700/20 text-slate-400',
  EXPIRED: 'border-slate-600/40 bg-slate-700/20 text-slate-400',
  UNKNOWN: 'border-[#ef4444]/50 bg-[#ef4444]/20 text-[#fca5a5]',
}

export function OrderStatusBadge({ status }: OrderStatusBadgeProps) {
  return (
    <span
      className={`inline-flex items-center rounded border px-2 py-0.5 font-mono text-[10px] font-semibold tracking-wide whitespace-nowrap ${ORDER_STATUS_CLASSES[status]}`}
    >
      {status}
    </span>
  )
}
