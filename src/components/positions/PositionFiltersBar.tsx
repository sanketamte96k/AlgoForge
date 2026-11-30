import { RotateCcw, Search } from 'lucide-react'
import type {
  PositionDirection,
  PositionInstrument,
  PositionLifecycleStatus,
  PositionTradingMode,
} from '../../types/positions'

export interface PositionFiltersState {
  search: string
  mode: 'ALL' | PositionTradingMode
  instrument: 'ALL' | PositionInstrument
  direction: 'ALL' | PositionDirection
  status: 'ALL' | PositionLifecycleStatus
  strategy: string
  startDate: string
  endDate: string
}

interface PositionFiltersBarProps {
  filters: PositionFiltersState
  strategyOptions: string[]
  onChange: (next: PositionFiltersState) => void
  onReset: () => void
}

export function PositionFiltersBar({
  filters,
  strategyOptions,
  onChange,
  onReset,
}: PositionFiltersBarProps) {
  const hasFilters =
    filters.search.trim() !== '' ||
    filters.mode !== 'ALL' ||
    filters.instrument !== 'ALL' ||
    filters.direction !== 'ALL' ||
    filters.status !== 'ALL' ||
    filters.strategy !== 'ALL' ||
    filters.startDate !== '' ||
    filters.endDate !== ''

  return (
    <section
      aria-label="Filter positions"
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
            onChange={(e) => onChange({ ...filters, search: e.target.value })}
            placeholder="Search ID, strategy, or pair..."
            aria-label="Search positions"
            className="w-full rounded-lg border border-[#252c38] bg-[#0b0d10] py-2 pl-8 pr-3 text-xs text-slate-100 placeholder:text-slate-500 outline-none focus:border-[#9fe870]"
          />
        </div>

        <div className="flex flex-wrap items-center gap-2 text-xs">
          {/* Trading Mode */}
          <div
            role="group"
            aria-label="Filter by trading mode"
            className="inline-flex rounded-lg border border-[#252c38] bg-[#0b0d10] p-0.5"
          >
            {(['ALL', 'Paper', 'Live Preview'] as const).map((m) => (
              <button
                key={m}
                type="button"
                onClick={() => onChange({ ...filters, mode: m })}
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
            aria-label="Filter by instrument"
            value={filters.instrument}
            onChange={(e) =>
              onChange({
                ...filters,
                instrument: e.target.value as 'ALL' | PositionInstrument,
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
            aria-label="Filter by direction"
            value={filters.direction}
            onChange={(e) =>
              onChange({
                ...filters,
                direction: e.target.value as 'ALL' | PositionDirection,
              })
            }
            className="rounded-lg border border-[#252c38] bg-[#0b0d10] px-2.5 py-1.5 text-slate-200 outline-none focus:border-[#9fe870]"
          >
            <option value="ALL">Long & Short</option>
            <option value="Long">Long</option>
            <option value="Short">Short</option>
          </select>

          <select
            aria-label="Filter by position status"
            value={filters.status}
            onChange={(e) =>
              onChange({
                ...filters,
                status: e.target.value as 'ALL' | PositionLifecycleStatus,
              })
            }
            className="rounded-lg border border-[#252c38] bg-[#0b0d10] px-2.5 py-1.5 text-slate-200 outline-none focus:border-[#9fe870]"
          >
            <option value="ALL">All Statuses</option>
            <option value="Open">Open</option>
            <option value="Closing">Closing</option>
            <option value="Closed">Closed</option>
          </select>

          <select
            aria-label="Filter by strategy"
            value={filters.strategy}
            onChange={(e) => onChange({ ...filters, strategy: e.target.value })}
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
          <span className="text-slate-400">Open Date Range:</span>
          <input
            type="date"
            aria-label="Filter start date"
            value={filters.startDate}
            onChange={(e) => onChange({ ...filters, startDate: e.target.value })}
            className="rounded-lg border border-[#252c38] bg-[#0b0d10] px-2.5 py-1 font-mono text-slate-200 outline-none focus:border-[#9fe870]"
          />
          <span className="text-slate-500">to</span>
          <input
            type="date"
            aria-label="Filter end date"
            value={filters.endDate}
            onChange={(e) => onChange({ ...filters, endDate: e.target.value })}
            className="rounded-lg border border-[#252c38] bg-[#0b0d10] px-2.5 py-1 font-mono text-slate-200 outline-none focus:border-[#9fe870]"
          />
        </div>

        {hasFilters && (
          <button
            type="button"
            onClick={onReset}
            className="inline-flex items-center gap-1.5 rounded-lg border border-[#252c38] bg-[#181d26] px-2.5 py-1 text-slate-300 hover:text-white"
          >
            <RotateCcw className="h-3 w-3" />
            Reset Filters
          </button>
        )}
      </div>
    </section>
  )
}
