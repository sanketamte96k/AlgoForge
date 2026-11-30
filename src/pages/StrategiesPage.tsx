import {
  Activity,
  BarChart2,
  ChevronDown,
  ChevronRight,
  Edit3,
  FlaskConical,
  Layers,
  Pause,
  Play,
  Plus,
  RotateCcw,
  Search,
  Wrench,
} from 'lucide-react'
import { Fragment, useMemo, useState } from 'react'
import { MetricCard } from '../components/MetricCard'
import { PageHeader } from '../components/PageHeader'
import { StrategyConfigModal } from '../components/strategies/StrategyConfigModal'
import {
  StrategyDetailsPanel,
  type StrategyDetailTab,
} from '../components/strategies/StrategyDetailsPanel'
import { StrategyStatusBadge } from '../components/strategies/StrategyStatusBadge'
import {
  DEMO_STRATEGIES_CATALOG,
  LIFECYCLE_STATUSES,
} from '../services/mockStrategiesData'
import type {
  StrategyDirection,
  StrategyInstrument,
  StrategyLifecycleStatus,
  StrategyRecord,
} from '../types/strategy'
import { formatCurrency } from '../utils/formatters'

function canTogglePause(status: StrategyLifecycleStatus): boolean {
  return (
    status === 'Paper Trading' ||
    status === 'Live' ||
    status === 'Approved' ||
    status === 'Paused'
  )
}

export function StrategiesPage() {
  const [strategies, setStrategies] = useState<StrategyRecord[]>(
    DEMO_STRATEGIES_CATALOG,
  )
  const [searchQuery, setSearchQuery] = useState('')
  const [instrumentFilter, setInstrumentFilter] = useState<'ALL' | StrategyInstrument>('ALL')
  const [directionFilter, setDirectionFilter] = useState<'ALL' | StrategyDirection>('ALL')
  const [statusFilter, setStatusFilter] = useState<'ALL' | StrategyLifecycleStatus>('ALL')

  const [expandedId, setExpandedId] = useState<string | null>(
    DEMO_STRATEGIES_CATALOG[0]?.id ?? null,
  )
  const [detailTab, setDetailTab] = useState<StrategyDetailTab>('performance')

  const [modalState, setModalState] = useState<
    | { open: false }
    | { open: true; mode: 'create' }
    | { open: true; mode: 'edit'; strategy: StrategyRecord }
  >({ open: false })

  const summary = useMemo(() => {
    const total = strategies.length
    const active = strategies.filter(
      (s) => s.status === 'Paper Trading' || s.status === 'Live',
    ).length
    const testing = strategies.filter(
      (s) => s.status === 'Backtesting' || s.status === 'Validation',
    ).length
    const development = strategies.filter((s) => s.status === 'Development').length
    return { total, active, testing, development }
  }, [strategies])

  const filteredStrategies = useMemo(() => {
    const q = searchQuery.trim().toLowerCase()
    return strategies.filter((strategy) => {
      if (instrumentFilter !== 'ALL' && strategy.instrument !== instrumentFilter) {
        return false
      }
      if (directionFilter !== 'ALL' && strategy.direction !== directionFilter) {
        return false
      }
      if (statusFilter !== 'ALL' && strategy.status !== statusFilter) {
        return false
      }
      if (!q) return true
      return (
        strategy.name.toLowerCase().includes(q) ||
        strategy.version.toLowerCase().includes(q) ||
        strategy.pair.toLowerCase().includes(q) ||
        strategy.instrument.toLowerCase().includes(q) ||
        strategy.overview.toLowerCase().includes(q)
      )
    })
  }, [strategies, searchQuery, instrumentFilter, directionFilter, statusFilter])

  const hasActiveFilters =
    searchQuery.trim() !== '' ||
    instrumentFilter !== 'ALL' ||
    directionFilter !== 'ALL' ||
    statusFilter !== 'ALL'

  const resetFilters = () => {
    setSearchQuery('')
    setInstrumentFilter('ALL')
    setDirectionFilter('ALL')
    setStatusFilter('ALL')
  }

  const toggleExpand = (id: string) => {
    setExpandedId((prev) => (prev === id ? null : id))
  }

  const handleViewPerformance = (id: string) => {
    setExpandedId(id)
    setDetailTab('performance')
  }

  const handleTogglePause = (strategy: StrategyRecord) => {
    if (!canTogglePause(strategy.status)) return
    setStrategies((prev) =>
      prev.map((item) => {
        if (item.id !== strategy.id) return item
        const nextStatus: StrategyLifecycleStatus =
          item.status === 'Paused' ? 'Paper Trading' : 'Paused'
        return { ...item, status: nextStatus }
      }),
    )
  }

  const handleSaveStrategy = (saved: StrategyRecord) => {
    setStrategies((prev) => {
      const exists = prev.some((item) => item.id === saved.id)
      if (exists) {
        return prev.map((item) => (item.id === saved.id ? saved : item))
      }
      return [saved, ...prev]
    })
    setExpandedId(saved.id)
    setModalState({ open: false })
  }

  return (
    <div className="space-y-4 sm:space-y-5">
      <PageHeader
        title="Strategies"
        description="Manage, monitor and evaluate trading strategies."
        badge="DEMO DATA"
        actions={
          <button
            type="button"
            onClick={() => setModalState({ open: true, mode: 'create' })}
            className="inline-flex items-center gap-2 rounded-lg bg-[#9fe870] px-3.5 py-2 text-xs font-semibold text-[#0b0d10] transition-colors hover:bg-[#b5f28d]"
          >
            <Plus className="h-4 w-4" aria-hidden="true" />
            Add Strategy
          </button>
        }
      />

      {/* Search & Filters Bar */}
      <section
        aria-label="Search and filter strategies"
        className="flex flex-col gap-3 rounded-xl border border-[#252c38] bg-[#13171e] p-3.5 lg:flex-row lg:items-center lg:justify-between"
      >
        <div className="relative flex-1 lg:max-w-sm">
          <Search
            className="pointer-events-none absolute left-3 top-1/2 h-4 w-4 -translate-y-1/2 text-slate-500"
            aria-hidden="true"
          />
          <input
            type="search"
            value={searchQuery}
            onChange={(e) => setSearchQuery(e.target.value)}
            placeholder="Search strategies by name, version, or pair..."
            aria-label="Search strategies"
            className="w-full rounded-lg border border-[#252c38] bg-[#0b0d10] py-2 pl-9 pr-3 text-xs text-slate-100 placeholder:text-slate-500 outline-none focus:border-[#9fe870]"
          />
        </div>

        <div className="flex flex-wrap items-center gap-2.5 text-xs">
          <select
            aria-label="Filter by instrument"
            value={instrumentFilter}
            onChange={(e) =>
              setInstrumentFilter(e.target.value as 'ALL' | StrategyInstrument)
            }
            className="rounded-lg border border-[#252c38] bg-[#0b0d10] px-3 py-2 text-slate-200 outline-none focus:border-[#9fe870]"
          >
            <option value="ALL">All Instruments</option>
            <option value="BTC">BTC</option>
            <option value="ETH">ETH</option>
            <option value="PAXG">PAXG</option>
          </select>

          <select
            aria-label="Filter by direction"
            value={directionFilter}
            onChange={(e) =>
              setDirectionFilter(e.target.value as 'ALL' | StrategyDirection)
            }
            className="rounded-lg border border-[#252c38] bg-[#0b0d10] px-3 py-2 text-slate-200 outline-none focus:border-[#9fe870]"
          >
            <option value="ALL">All Directions</option>
            <option value="Long">Long</option>
            <option value="Short">Short</option>
            <option value="Both">Both</option>
          </select>

          <select
            aria-label="Filter by lifecycle status"
            value={statusFilter}
            onChange={(e) =>
              setStatusFilter(e.target.value as 'ALL' | StrategyLifecycleStatus)
            }
            className="rounded-lg border border-[#252c38] bg-[#0b0d10] px-3 py-2 text-slate-200 outline-none focus:border-[#9fe870]"
          >
            <option value="ALL">All Statuses</option>
            {LIFECYCLE_STATUSES.map((status) => (
              <option key={status} value={status}>
                {status}
              </option>
            ))}
          </select>

          {hasActiveFilters && (
            <button
              type="button"
              onClick={resetFilters}
              className="inline-flex items-center gap-1.5 rounded-lg border border-[#252c38] bg-[#181d26] px-2.5 py-2 text-slate-300 hover:border-[#323c4c] hover:text-white"
            >
              <RotateCcw className="h-3.5 w-3.5" aria-hidden="true" />
              Reset
            </button>
          )}
        </div>
      </section>

      {/* Summary Cards */}
      <section
        aria-label="Strategy summary metrics"
        className="grid gap-3.5 sm:grid-cols-2 xl:grid-cols-4"
      >
        <MetricCard
          label="Total Strategies"
          value={String(summary.total)}
          delta={`${filteredStrategies.length} shown`}
          deltaTone="neutral"
          sublabel="DEMO DATA • Catalogued blueprints"
          icon={<Layers className="h-4 w-4" aria-hidden="true" />}
        />
        <MetricCard
          label="Active Strategies"
          value={String(summary.active)}
          delta="Simulated UI"
          deltaTone="profit"
          sublabel="DEMO DATA • Paper & preview feeds"
          icon={<Activity className="h-4 w-4" aria-hidden="true" />}
        />
        <MetricCard
          label="Under Testing"
          value={String(summary.testing)}
          delta="Backtest & Valid."
          deltaTone="neutral"
          sublabel="DEMO DATA • Historical & walk-forward"
          icon={<FlaskConical className="h-4 w-4" aria-hidden="true" />}
        />
        <MetricCard
          label="In Development"
          value={String(summary.development)}
          delta="Drafting"
          deltaTone="neutral"
          sublabel="DEMO DATA • Local sandbox prototypes"
          icon={<Wrench className="h-4 w-4" aria-hidden="true" />}
        />
      </section>

      {/* Strategy Management Table */}
      <section className="overflow-hidden rounded-xl border border-[#252c38] bg-[#13171e]">
        <div className="flex flex-wrap items-center justify-between gap-2 border-b border-[#252c38] px-4 py-3">
          <div>
            <h2 className="text-sm font-semibold text-slate-100">
              Strategy Catalog
            </h2>
            <p className="text-xs text-slate-400">
              Click any strategy row to inspect simulated net P&L, parameters, risk, and validation history.
            </p>
          </div>
          <span className="rounded border border-[#252c38] bg-[#181d26] px-2 py-0.5 text-[10px] font-semibold uppercase tracking-wider text-slate-400">
            DEMO DATA • No Real Execution
          </span>
        </div>

        <div className="overflow-x-auto">
          <table className="w-full min-w-[980px] text-left text-xs">
            <thead>
              <tr className="border-b border-[#252c38] bg-[#11151b] text-[11px] font-semibold uppercase tracking-wider text-slate-500">
                <th className="py-3 pl-4 pr-3">Strategy & Version</th>
                <th className="px-3 py-3">Instrument</th>
                <th className="px-3 py-3">Direction</th>
                <th className="px-3 py-3">Timeframe</th>
                <th className="px-3 py-3">Lifecycle Status</th>
                <th className="px-3 py-3 text-right">Net P&L</th>
                <th className="px-3 py-3 text-right">Win Rate</th>
                <th className="px-3 py-3 text-right">Profit Factor</th>
                <th className="px-3 py-3 text-right">Max Drawdown</th>
                <th className="py-3 pl-3 pr-4 text-right">Actions</th>
              </tr>
            </thead>
            <tbody className="divide-y divide-[#202733]">
              {filteredStrategies.length === 0 ? (
                <tr>
                  <td
                    colSpan={10}
                    className="py-10 text-center text-sm text-slate-400"
                  >
                    No demo strategies match your current search or filter criteria.
                  </td>
                </tr>
              ) : (
                filteredStrategies.map((strategy) => {
                  const isExpanded = expandedId === strategy.id
                  const pauseSupported = canTogglePause(strategy.status)
                  const isPaused = strategy.status === 'Paused'

                  return (
                    <Fragment key={strategy.id}>
                      <tr
                        onClick={() => toggleExpand(strategy.id)}
                        className={`cursor-pointer transition-colors ${
                          isExpanded
                            ? 'bg-[#181d26]'
                            : 'hover:bg-[#181d26]/65'
                        }`}
                      >
                        <td className="py-2.5 pl-4 pr-3">
                          <div className="flex items-center gap-2.5">
                            <span className="text-slate-500">
                              {isExpanded ? (
                                <ChevronDown className="h-4 w-4 text-[#9fe870]" />
                              ) : (
                                <ChevronRight className="h-4 w-4" />
                              )}
                            </span>
                            <div>
                              <div className="font-semibold text-slate-100">
                                {strategy.name}
                              </div>
                              <div className="font-mono text-[11px] text-slate-500">
                                {strategy.version}
                              </div>
                            </div>
                          </div>
                        </td>
                        <td className="px-3 py-3.5">
                          <span className="inline-flex rounded border border-[#252c38] bg-[#181d26] px-2 py-0.5 font-mono font-medium text-slate-200">
                            {strategy.instrument}
                          </span>
                        </td>
                        <td className="px-3 py-3.5 text-slate-300">
                          {strategy.direction}
                        </td>
                        <td className="px-3 py-3.5 font-mono text-slate-300">
                          {strategy.timeframe}
                        </td>
                        <td className="px-3 py-3.5">
                          <StrategyStatusBadge status={strategy.status} />
                        </td>
                        <td
                          className={`tabular-nums px-3 py-3.5 text-right font-semibold ${
                            strategy.netPnl > 0
                              ? 'text-[#4ade80]'
                              : strategy.netPnl < 0
                                ? 'text-[#f87171]'
                                : 'text-slate-400'
                          }`}
                        >
                          {formatCurrency(strategy.netPnl, true)}
                        </td>
                        <td className="tabular-nums px-3 py-3.5 text-right text-slate-200">
                          {strategy.winRatePct.toFixed(1)}%
                        </td>
                        <td className="tabular-nums px-3 py-3.5 text-right text-slate-200">
                          {strategy.profitFactor.toFixed(2)}
                        </td>
                        <td
                          className={`tabular-nums px-3 py-3.5 text-right font-medium ${
                            strategy.maxDrawdownPct < 0
                              ? 'text-[#f87171]'
                              : 'text-slate-400'
                          }`}
                        >
                          {strategy.maxDrawdownPct.toFixed(1)}%
                        </td>
                        <td
                          className="py-3.5 pl-3 pr-4 text-right"
                          onClick={(e) => e.stopPropagation()}
                        >
                          <div className="inline-flex items-center justify-end gap-1.5">
                            <button
                              type="button"
                              onClick={() => handleViewPerformance(strategy.id)}
                              title="View performance"
                              aria-label={`View performance for ${strategy.name}`}
                              className="inline-flex h-7 items-center gap-1 rounded border border-[#252c38] bg-[#161b23] px-2 text-[11px] font-medium text-slate-300 hover:border-[#323c4c] hover:text-white"
                            >
                              <BarChart2 className="h-3.5 w-3.5 text-[#9fe870]" />
                              <span className="hidden xl:inline">Perf</span>
                            </button>

                            <button
                              type="button"
                              onClick={() =>
                                setModalState({
                                  open: true,
                                  mode: 'edit',
                                  strategy,
                                })
                              }
                              title="Edit configuration"
                              aria-label={`Edit configuration for ${strategy.name}`}
                              className="inline-flex h-7 w-7 items-center justify-center rounded border border-[#252c38] bg-[#161b23] text-slate-300 hover:border-[#323c4c] hover:text-white"
                            >
                              <Edit3 className="h-3.5 w-3.5" />
                            </button>

                            {pauseSupported && (
                              <button
                                type="button"
                                onClick={() => handleTogglePause(strategy)}
                                title={
                                  isPaused
                                    ? 'Resume in Paper Trading UI'
                                    : 'Pause strategy UI state'
                                }
                                aria-label={
                                  isPaused
                                    ? `Resume ${strategy.name}`
                                    : `Pause ${strategy.name}`
                                }
                                className={`inline-flex h-7 w-7 items-center justify-center rounded border ${
                                  isPaused
                                    ? 'border-[#9fe870]/35 bg-[#9fe870]/10 text-[#9fe870] hover:bg-[#9fe870]/20'
                                    : 'border-[#252c38] bg-[#161b23] text-slate-300 hover:border-[#323c4c] hover:text-white'
                                }`}
                              >
                                {isPaused ? (
                                  <Play className="h-3.5 w-3.5" />
                                ) : (
                                  <Pause className="h-3.5 w-3.5" />
                                )}
                              </button>
                            )}
                          </div>
                        </td>
                      </tr>

                      {isExpanded && (
                        <tr>
                          <td colSpan={10} className="p-0">
                            <StrategyDetailsPanel
                              strategy={strategy}
                              activeTab={detailTab}
                              onChangeTab={setDetailTab}
                              onEdit={(target) =>
                                setModalState({
                                  open: true,
                                  mode: 'edit',
                                  strategy: target,
                                })
                              }
                              onClose={() => setExpandedId(null)}
                            />
                          </td>
                        </tr>
                      )}
                    </Fragment>
                  )
                })
              )}
            </tbody>
          </table>
        </div>
      </section>

      {modalState.open && (
        <StrategyConfigModal
          mode={modalState.mode}
          initialStrategy={
            modalState.mode === 'edit' ? modalState.strategy : undefined
          }
          onClose={() => setModalState({ open: false })}
          onSave={handleSaveStrategy}
        />
      )}
    </div>
  )
}
