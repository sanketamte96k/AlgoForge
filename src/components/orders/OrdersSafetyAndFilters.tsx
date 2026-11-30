import {
  AlertTriangle,
  CopyCheck,
  RotateCcw,
  Search,
  ShieldAlert,
  WifiOff,
  XCircle,
} from 'lucide-react'
import { ORDER_LIFECYCLE_STATES } from '../../services/mockOrdersData'
import type {
  OrderInstrument,
  OrderLifecycleState,
  OrderTradingMode,
} from '../../types/orders'

export interface OrdersFilterState {
  search: string
  mode: 'ALL' | OrderTradingMode
  instrument: 'ALL' | OrderInstrument
  status: 'ALL' | OrderLifecycleState
  strategy: string
  startDate: string
  endDate: string
}

interface OrdersSafetyAndFiltersProps {
  filters: OrdersFilterState
  strategyOptions: string[]
  pendingEntriesCount: number
  duplicateCount: number
  unknownCount: number
  rejectedCount: number
  staleDataWarning: boolean
  onChangeFilters: (next: OrdersFilterState) => void
  onResetFilters: () => void
  onToggleStaleData: () => void
  onCancelPendingEntries: () => void
}

export function OrdersSafetyAndFilters({
  filters,
  strategyOptions,
  pendingEntriesCount,
  duplicateCount,
  unknownCount,
  rejectedCount,
  staleDataWarning,
  onChangeFilters,
  onResetFilters,
  onToggleStaleData,
  onCancelPendingEntries,
}: OrdersSafetyAndFiltersProps) {
  const hasFilters =
    filters.search.trim() !== '' ||
    filters.mode !== 'ALL' ||
    filters.instrument !== 'ALL' ||
    filters.status !== 'ALL' ||
    filters.strategy !== 'ALL' ||
    filters.startDate !== '' ||
    filters.endDate !== ''

  return (
    <div className="space-y-4">
      {/* Safety Controls & Warnings Banner */}
      <section
        aria-label="Order safety controls and alerts"
        className="rounded-xl border border-[#252c38] bg-[#13171e] p-4 space-y-3"
      >
        <div className="flex flex-wrap items-center justify-between gap-2">
          <div className="flex items-center gap-2 text-xs font-semibold text-slate-200">
            <ShieldAlert className="h-4 w-4 text-amber-400" aria-hidden="true" />
            <span>Execution Safety Controls (Frontend Simulation Only)</span>
          </div>

          <div className="flex flex-wrap items-center gap-2 text-xs">
            <button
              type="button"
              onClick={onToggleStaleData}
              className="rounded-lg border border-[#252c38] bg-[#181d26] px-2.5 py-1.5 text-slate-300 hover:text-white"
            >
              {staleDataWarning ? 'Clear Stale-Data Sim' : 'Simulate Stale Data'}
            </button>

            <button
              type="button"
              disabled={pendingEntriesCount === 0}
              onClick={onCancelPendingEntries}
              className="inline-flex items-center gap-1.5 rounded-lg border border-[#ef4444]/40 bg-[#ef4444]/12 px-3 py-1.5 font-semibold text-[#fca5a5] hover:bg-[#ef4444]/20 disabled:opacity-45"
            >
              <XCircle className="h-3.5 w-3.5" aria-hidden="true" />
              Cancel Pending Entries ({pendingEntriesCount}) (Sim)
            </button>
          </div>
        </div>

        <div className="grid gap-2.5 md:grid-cols-3 text-xs">
          {duplicateCount > 0 && (
            <div className="flex items-start gap-2 rounded-lg border border-amber-500/35 bg-amber-500/10 p-2.5 text-amber-100">
              <CopyCheck className="mt-0.5 h-4 w-4 shrink-0 text-amber-400" />
              <div>
                <p className="font-semibold text-amber-300">
                  Duplicate-Order Warning ({duplicateCount})
                </p>
                <p className="text-[11px] text-amber-100/80">
                  Potential overlapping entry order detected in simulated queue. Inspect before submitting new entries.
                </p>
              </div>
            </div>
          )}

          {(unknownCount > 0 || rejectedCount > 0) && (
            <div className="flex items-start gap-2 rounded-lg border border-[#ef4444]/35 bg-[#ef4444]/10 p-2.5 text-[#fca5a5]">
              <AlertTriangle className="mt-0.5 h-4 w-4 shrink-0 text-[#ef4444]" />
              <div>
                <p className="font-semibold text-[#f87171]">
                  Execution Failure / UNKNOWN Alert
                </p>
                <p className="text-[11px]">
                  {unknownCount} UNKNOWN and {rejectedCount} REJECTED order(s). Automatic retries are disabled; reconcile UNKNOWN orders first.
                </p>
              </div>
            </div>
          )}

          {staleDataWarning && (
            <div className="flex items-start gap-2 rounded-lg border border-amber-500/35 bg-amber-500/10 p-2.5 text-amber-100">
              <WifiOff className="mt-0.5 h-4 w-4 shrink-0 text-amber-400" />
              <div>
                <p className="font-semibold text-amber-300">
                  Stale-Data Warning (Simulated)
                </p>
                <p className="text-[11px] text-amber-100/80">
                  Market feed offline; simulated execution quotes are static DEMO DATA and do not reflect live order books.
                </p>
              </div>
            </div>
          )}
        </div>
      </section>

      {/* Search & Filter Controls */}
      <section
        aria-label="Filter orders"
        className="rounded-xl border border-[#252c38] bg-[#13171e] p-4 space-y-3"
      >
        <div className="flex flex-col gap-3 lg:flex-row lg:items-center lg:justify-between">
          <div className="relative flex-1 lg:max-w-xs">
            <Search
              className="pointer-events-none absolute left-3 top-1/2 h-3.5 w-3.5 -translate-y-1/2 text-slate-500"
              aria-hidden="true"
            />
            <input
              type="search"
              value={filters.search}
              onChange={(e) =>
                onChangeFilters({ ...filters, search: e.target.value })
              }
              placeholder="Search Order ID, strategy, or pair..."
              aria-label="Search orders"
              className="w-full rounded-lg border border-[#252c38] bg-[#0b0d10] py-2 pl-8 pr-3 text-xs text-slate-100 placeholder:text-slate-500 outline-none focus:border-[#9fe870]"
            />
          </div>

          <div className="flex flex-wrap items-center gap-2 text-xs">
            <div
              role="group"
              aria-label="Filter by trading mode"
              className="inline-flex rounded-lg border border-[#252c38] bg-[#0b0d10] p-0.5"
            >
              {(['ALL', 'Paper', 'Live Preview'] as const).map((m) => (
                <button
                  key={m}
                  type="button"
                  onClick={() => onChangeFilters({ ...filters, mode: m })}
                  className={`rounded-md px-2.5 py-1 font-medium transition-colors ${
                    filters.mode === m
                      ? 'bg-[#9fe870]/15 text-[#9fe870]'
                      : 'text-slate-400 hover:text-slate-200'
                  }`}
                >
                  {m === 'ALL' ? 'All Modes' : m}
                </button>
              ))}
            </div>

            <select
              aria-label="Filter orders by instrument"
              value={filters.instrument}
              onChange={(e) =>
                onChangeFilters({
                  ...filters,
                  instrument: e.target.value as 'ALL' | OrderInstrument,
                })
              }
              className="rounded-lg border border-[#252c38] bg-[#0b0d10] px-2.5 py-1.5 text-slate-200 outline-none focus:border-[#9fe870]"
            >
              <option value="ALL">All Instruments</option>
              <option value="BTC">BTC</option>
              <option value="ETH">ETH</option>
              <option value="PAXG">PAXG</option>
            </select>

            <select
              aria-label="Filter orders by status"
              value={filters.status}
              onChange={(e) =>
                onChangeFilters({
                  ...filters,
                  status: e.target.value as 'ALL' | OrderLifecycleState,
                })
              }
              className="rounded-lg border border-[#252c38] bg-[#0b0d10] px-2.5 py-1.5 font-mono text-slate-200 outline-none focus:border-[#9fe870]"
            >
              <option value="ALL">All Statuses</option>
              {ORDER_LIFECYCLE_STATES.map((st) => (
                <option key={st} value={st}>
                  {st}
                </option>
              ))}
            </select>

            <select
              aria-label="Filter orders by strategy"
              value={filters.strategy}
              onChange={(e) =>
                onChangeFilters({ ...filters, strategy: e.target.value })
              }
              className="rounded-lg border border-[#252c38] bg-[#0b0d10] px-2.5 py-1.5 text-slate-200 outline-none focus:border-[#9fe870]"
            >
              <option value="ALL">All Strategies</option>
              {strategyOptions.map((s) => (
                <option key={s} value={s}>
                  {s}
                </option>
              ))}
            </select>
          </div>
        </div>

        <div className="flex flex-wrap items-center justify-between gap-2 border-t border-[#252c38] pt-2.5 text-xs">
          <div className="flex flex-wrap items-center gap-2">
            <span className="text-slate-400">Created Date Range:</span>
            <input
              type="date"
              aria-label="Filter orders start date"
              value={filters.startDate}
              onChange={(e) =>
                onChangeFilters({ ...filters, startDate: e.target.value })
              }
              className="rounded-lg border border-[#252c38] bg-[#0b0d10] px-2.5 py-1 font-mono text-slate-200 outline-none focus:border-[#9fe870]"
            />
            <span className="text-slate-500">to</span>
            <input
              type="date"
              aria-label="Filter orders end date"
              value={filters.endDate}
              onChange={(e) =>
                onChangeFilters({ ...filters, endDate: e.target.value })
              }
              className="rounded-lg border border-[#252c38] bg-[#0b0d10] px-2.5 py-1 font-mono text-slate-200 outline-none focus:border-[#9fe870]"
            />
          </div>

          {hasFilters && (
            <button
              type="button"
              onClick={onResetFilters}
              className="inline-flex items-center gap-1.5 rounded-lg border border-[#252c38] bg-[#181d26] px-2.5 py-1 text-slate-300 hover:text-white"
            >
              <RotateCcw className="h-3 w-3" />
              Reset Filters
            </button>
          )}
        </div>
      </section>
    </div>
  )
}
