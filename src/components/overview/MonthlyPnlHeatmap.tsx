import {
  Calendar,
  ChevronLeft,
  ChevronRight,
  RotateCcw,
} from 'lucide-react'
import { useMemo, useState } from 'react'
import {
  buildMonthlyDailyPnlCells,
  formatIsoDate,
  getMondayStartOffset,
  MONTH_FULL_NAMES,
  summarizeMonthlyHeatmap,
} from '../../services/mockOverviewData'
import type { DailyPnlCell } from '../../types/trading'
import { formatCurrency } from '../../utils/formatters'
import { ChartCard } from '../ChartCard'

const WEEKDAYS = ['Mon', 'Tue', 'Wed', 'Thu', 'Fri', 'Sat', 'Sun'] as const

function formatCompactUsd(amount: number): string {
  const abs = Math.abs(amount)
  const sign = amount > 0 ? '+' : amount < 0 ? '-' : ''
  if (abs >= 1000) {
    return `${sign}$${(abs / 1000).toFixed(1)}k`
  }
  return `${sign}$${abs.toFixed(0)}`
}

function getIntensityClasses(
  cell: DailyPnlCell,
  maxProfit: number,
  maxLossAbs: number,
): string {
  if (cell.status === 'future') {
    return 'border-[#1a202a] bg-[#0d1015] text-slate-600 opacity-55 cursor-not-allowed'
  }
  if (cell.status === 'no_trades') {
    return 'border-[#252c38] bg-[#161b23] text-slate-400 hover:border-[#323c4c] hover:bg-[#1a202a]'
  }
  if (cell.netPnl === 0) {
    return 'border-sky-400/35 bg-sky-500/10 text-sky-200 hover:border-sky-400/60 hover:bg-sky-500/18'
  }
  if (cell.netPnl > 0) {
    const ratio = maxProfit > 0 ? cell.netPnl / maxProfit : 1
    if (ratio >= 0.66) {
      return 'border-[#22c55e]/75 bg-[#22c55e]/30 text-[#dcfce7] hover:border-[#4ade80] hover:bg-[#22c55e]/40'
    }
    if (ratio >= 0.33) {
      return 'border-[#22c55e]/45 bg-[#22c55e]/16 text-[#86efac] hover:border-[#22c55e]/70 hover:bg-[#22c55e]/25'
    }
    return 'border-[#22c55e]/25 bg-[#102218] text-[#4ade80] hover:border-[#22c55e]/45 hover:bg-[#152d20]'
  }

  const lossRatio = maxLossAbs > 0 ? Math.abs(cell.netPnl) / maxLossAbs : 1
  if (lossRatio >= 0.66) {
    return 'border-[#ef4444]/75 bg-[#ef4444]/30 text-[#fee2e2] hover:border-[#f87171] hover:bg-[#ef4444]/40'
  }
  if (lossRatio >= 0.33) {
    return 'border-[#ef4444]/45 bg-[#ef4444]/16 text-[#fca5a5] hover:border-[#ef4444]/70 hover:bg-[#ef4444]/25'
  }
  return 'border-[#ef4444]/25 bg-[#231215] text-[#f87171] hover:border-[#ef4444]/45 hover:bg-[#2e171b]'
}

function getDefaultSelectedDay(
  cells: DailyPnlCell[],
  todayIso: string,
): DailyPnlCell | null {
  const todayCell = cells.find((c) => c.isoDate === todayIso && c.status !== 'future')
  if (todayCell) return todayCell

  const tradedDays = cells.filter((c) => c.status === 'traded')
  if (tradedDays.length > 0) return tradedDays[tradedDays.length - 1]

  const pastNonTraded = cells.filter((c) => c.status !== 'future')
  if (pastNonTraded.length > 0) return pastNonTraded[pastNonTraded.length - 1]

  return cells[0] ?? null
}

export function MonthlyPnlHeatmap() {
  const [today] = useState(() => new Date())
  const todayYear = today.getFullYear()
  const todayMonth = today.getMonth()
  const todayDay = today.getDate()
  const todayIso = formatIsoDate(todayYear, todayMonth, todayDay)

  const yearOptions = useMemo(
    () => [todayYear - 2, todayYear - 1, todayYear, todayYear + 1],
    [todayYear],
  )
  const minYear = yearOptions[0]
  const maxYear = yearOptions[yearOptions.length - 1]

  const [selectedYear, setSelectedYear] = useState(todayYear)
  const [selectedMonth, setSelectedMonth] = useState(todayMonth)
  const [pinnedIso, setPinnedIso] = useState<string | null>(todayIso)
  const [hoveredIso, setHoveredIso] = useState<string | null>(null)

  const cells = useMemo(
    () => buildMonthlyDailyPnlCells(selectedYear, selectedMonth, today),
    [selectedYear, selectedMonth, today],
  )

  const summary = useMemo(() => summarizeMonthlyHeatmap(cells), [cells])

  const { maxProfit, maxLossAbs } = useMemo(() => {
    let maxP = 0
    let maxL = 0
    for (const c of cells) {
      if (c.status !== 'traded') continue
      if (c.netPnl > maxP) maxP = c.netPnl
      if (c.netPnl < 0 && Math.abs(c.netPnl) > maxL) {
        maxL = Math.abs(c.netPnl)
      }
    }
    return { maxProfit: maxP, maxLossAbs: maxL }
  }, [cells])

  const leadingEmptyCount = useMemo(
    () => getMondayStartOffset(selectedYear, selectedMonth),
    [selectedYear, selectedMonth],
  )

  const trailingEmptyCount = useMemo(() => {
    const total = leadingEmptyCount + cells.length
    const rem = total % 7
    return rem === 0 ? 0 : 7 - rem
  }, [leadingEmptyCount, cells.length])

  const selectedDay = useMemo(() => {
    const match = pinnedIso ? cells.find((c) => c.isoDate === pinnedIso) : null
    if (match && match.status !== 'future') return match
    return getDefaultSelectedDay(cells, todayIso)
  }, [cells, pinnedIso, todayIso])

  const activeInspectionDay = useMemo(() => {
    if (hoveredIso) {
      const hovered = cells.find((c) => c.isoDate === hoveredIso)
      if (hovered && hovered.status !== 'future') return hovered
    }
    return selectedDay
  }, [cells, hoveredIso, selectedDay])

  const isCurrentMonth =
    selectedYear === todayYear && selectedMonth === todayMonth

  const canGoPrev = !(selectedYear === minYear && selectedMonth === 0)
  const canGoNext = !(selectedYear === maxYear && selectedMonth === 11)

  const handlePrevMonth = () => {
    if (!canGoPrev) return
    setHoveredIso(null)
    if (selectedMonth === 0) {
      setSelectedYear((y) => y - 1)
      setSelectedMonth(11)
    } else {
      setSelectedMonth((m) => m - 1)
    }
    setPinnedIso(null)
  }

  const handleNextMonth = () => {
    if (!canGoNext) return
    setHoveredIso(null)
    if (selectedMonth === 11) {
      setSelectedYear((y) => y + 1)
      setSelectedMonth(0)
    } else {
      setSelectedMonth((m) => m + 1)
    }
    setPinnedIso(null)
  }

  const handleJumpCurrentMonth = () => {
    setHoveredIso(null)
    setSelectedYear(todayYear)
    setSelectedMonth(todayMonth)
    setPinnedIso(todayIso)
  }

  return (
    <ChartCard
      title="Monthly P&L Heatmap"
      subtitle={`${MONTH_FULL_NAMES[selectedMonth]} ${selectedYear} • Net daily P&L after fees & funding (Monday–Sunday)`}
      badge="DEMO DATA"
      action={
        <div className="flex flex-wrap items-center gap-1.5 text-xs">
          <button
            type="button"
            onClick={handlePrevMonth}
            disabled={!canGoPrev}
            aria-label="Previous month"
            className="inline-flex h-7.5 w-7.5 items-center justify-center rounded-lg border border-[#252c38] bg-[#161b23] text-slate-300 transition-colors hover:border-[#323c4c] hover:text-white disabled:cursor-not-allowed disabled:opacity-40"
          >
            <ChevronLeft className="h-3.5 w-3.5" aria-hidden="true" />
          </button>

          <select
            aria-label="Select month"
            value={selectedMonth}
            onChange={(e) => {
              setSelectedMonth(Number(e.target.value))
              setHoveredIso(null)
              setPinnedIso(null)
            }}
            className="h-7.5 rounded-lg border border-[#252c38] bg-[#0b0d10] px-2 text-xs font-medium text-slate-200 outline-none focus:border-[#9fe870]"
          >
            {MONTH_FULL_NAMES.map((name, idx) => (
              <option key={name} value={idx}>
                {name}
              </option>
            ))}
          </select>

          <select
            aria-label="Select year"
            value={selectedYear}
            onChange={(e) => {
              setSelectedYear(Number(e.target.value))
              setHoveredIso(null)
              setPinnedIso(null)
            }}
            className="h-7.5 rounded-lg border border-[#252c38] bg-[#0b0d10] px-2 font-mono text-xs font-medium text-slate-200 outline-none focus:border-[#9fe870]"
          >
            {yearOptions.map((year) => (
              <option key={year} value={year}>
                {year}
              </option>
            ))}
          </select>

          <button
            type="button"
            onClick={handleNextMonth}
            disabled={!canGoNext}
            aria-label="Next month"
            className="inline-flex h-7.5 w-7.5 items-center justify-center rounded-lg border border-[#252c38] bg-[#161b23] text-slate-300 transition-colors hover:border-[#323c4c] hover:text-white disabled:cursor-not-allowed disabled:opacity-40"
          >
            <ChevronRight className="h-3.5 w-3.5" aria-hidden="true" />
          </button>

          <button
            type="button"
            onClick={handleJumpCurrentMonth}
            disabled={isCurrentMonth}
            className={`inline-flex h-7.5 items-center gap-1 rounded-lg border px-2.5 text-[11px] font-medium transition-colors ${
              isCurrentMonth
                ? 'border-[#252c38] bg-[#161b23] text-slate-500 cursor-default'
                : 'border-[#9fe870]/40 bg-[#9fe870]/10 text-[#9fe870] hover:bg-[#9fe870]/20'
            }`}
          >
            <RotateCcw className="h-3 w-3" aria-hidden="true" />
            <span>Current Month</span>
          </button>
        </div>
      }
    >
      <div className="space-y-3.5">
        {/* Monthly Summary Metrics Above Calendar */}
        <div
          aria-label="Monthly trading performance summary"
          className="grid grid-cols-2 gap-2.5 sm:grid-cols-3 lg:grid-cols-6"
        >
          <div className="rounded-lg border border-[#252c38] bg-[#161b23] px-3 py-2">
            <div className="text-[10px] font-medium uppercase tracking-wider text-slate-400">
              Monthly Net P&L
            </div>
            <div
              className={`tabular-nums mt-0.5 text-sm font-semibold sm:text-base ${
                summary.monthlyNetPnl > 0
                  ? 'text-[#4ade80]'
                  : summary.monthlyNetPnl < 0
                    ? 'text-[#f87171]'
                    : 'text-slate-200'
              }`}
            >
              {formatCurrency(summary.monthlyNetPnl, true)}
            </div>
          </div>

          <div className="rounded-lg border border-[#252c38] bg-[#161b23] px-3 py-2">
            <div className="text-[10px] font-medium uppercase tracking-wider text-slate-400">
              Profitable Days
            </div>
            <div className="tabular-nums mt-0.5 flex items-baseline gap-1.5">
              <span className="text-sm font-semibold text-[#4ade80] sm:text-base">
                {summary.profitableDays}
              </span>
              {summary.breakevenDays > 0 && (
                <span className="text-[10px] text-sky-300">
                  +{summary.breakevenDays} even
                </span>
              )}
            </div>
          </div>

          <div className="rounded-lg border border-[#252c38] bg-[#161b23] px-3 py-2">
            <div className="text-[10px] font-medium uppercase tracking-wider text-slate-400">
              Losing Days
            </div>
            <div className="tabular-nums mt-0.5 flex items-baseline gap-1.5">
              <span className="text-sm font-semibold text-[#f87171] sm:text-base">
                {summary.losingDays}
              </span>
              <span className="text-[10px] text-slate-500">
                {summary.noTradeDays} no-trade
              </span>
            </div>
          </div>

          <div className="rounded-lg border border-[#252c38] bg-[#161b23] px-3 py-2">
            <div className="text-[10px] font-medium uppercase tracking-wider text-slate-400">
              Total Trades
            </div>
            <div className="tabular-nums mt-0.5 text-sm font-semibold text-slate-100 sm:text-base">
              {summary.totalTrades}
            </div>
          </div>

          <div className="rounded-lg border border-[#252c38] bg-[#161b23] px-3 py-2">
            <div className="text-[10px] font-medium uppercase tracking-wider text-slate-400">
              Best Trading Day
            </div>
            {summary.bestDay ? (
              <div className="mt-0.5 flex items-baseline justify-between gap-1">
                <span
                  className={`tabular-nums text-sm font-semibold sm:text-base ${
                    summary.bestDay.netPnl >= 0 ? 'text-[#4ade80]' : 'text-[#f87171]'
                  }`}
                >
                  {formatCurrency(summary.bestDay.netPnl, true)}
                </span>
                <span className="truncate font-mono text-[10px] text-slate-400">
                  {summary.bestDay.dateLabel.replace(`, ${selectedYear}`, '')}
                </span>
              </div>
            ) : (
              <div className="mt-0.5 text-sm font-semibold text-slate-500">—</div>
            )}
          </div>

          <div className="rounded-lg border border-[#252c38] bg-[#161b23] px-3 py-2">
            <div className="text-[10px] font-medium uppercase tracking-wider text-slate-400">
              Worst Trading Day
            </div>
            {summary.worstDay ? (
              <div className="mt-0.5 flex items-baseline justify-between gap-1">
                <span
                  className={`tabular-nums text-sm font-semibold sm:text-base ${
                    summary.worstDay.netPnl < 0 ? 'text-[#f87171]' : 'text-slate-200'
                  }`}
                >
                  {formatCurrency(summary.worstDay.netPnl, true)}
                </span>
                <span className="truncate font-mono text-[10px] text-slate-400">
                  {summary.worstDay.dateLabel.replace(`, ${selectedYear}`, '')}
                </span>
              </div>
            ) : (
              <div className="mt-0.5 text-sm font-semibold text-slate-500">—</div>
            )}
          </div>
        </div>

        {/* Monday -> Sunday Calendar Header */}
        <div className="grid grid-cols-7 gap-1.5 sm:gap-2">
          {WEEKDAYS.map((day) => (
            <div
              key={day}
              className="pb-1 text-center text-[10px] font-semibold uppercase tracking-wider text-slate-500 sm:text-[11px]"
            >
              {day}
            </div>
          ))}

          {/* Leading offset placeholders for weekday alignment */}
          {Array.from({ length: leadingEmptyCount }).map((_, idx) => (
            <div
              key={`lead-${selectedYear}-${selectedMonth}-${idx}`}
              aria-hidden="true"
              className="min-h-[62px] rounded-lg border border-dashed border-[#1a202a] bg-[#0d1015]/50 sm:min-h-[76px]"
            />
          ))}

          {/* Calendar Days */}
          {cells.map((cell, idx) => {
            const gridCol = (leadingEmptyCount + idx) % 7
            const gridRow = Math.floor((leadingEmptyCount + idx) / 7)
            const isToday = cell.isoDate === todayIso
            const isSelected = selectedDay?.isoDate === cell.isoDate
            const isHovered = hoveredIso === cell.isoDate && cell.status !== 'future'
            const isFuture = cell.status === 'future'

            const horizontalAlign =
              gridCol <= 1
                ? 'left-0'
                : gridCol >= 5
                  ? 'right-0'
                  : 'left-1/2 -translate-x-1/2'

            const verticalAlign =
              gridRow === 0 ? 'top-full mt-2' : 'bottom-full mb-2'

            return (
              <div key={cell.isoDate} className="relative">
                <button
                  type="button"
                  disabled={isFuture}
                  aria-disabled={isFuture}
                  aria-label={`${cell.dateLabel}: ${
                    cell.status === 'future'
                      ? 'Future date'
                      : cell.status === 'no_trades'
                        ? 'No trades'
                        : `Net P&L ${formatCurrency(cell.netPnl, true)}, ${cell.trades} trades`
                  }`}
                  onMouseEnter={() => {
                    if (!isFuture) setHoveredIso(cell.isoDate)
                  }}
                  onMouseLeave={() => {
                    setHoveredIso((curr) => (curr === cell.isoDate ? null : curr))
                  }}
                  onFocus={() => {
                    if (!isFuture) setHoveredIso(cell.isoDate)
                  }}
                  onBlur={() => {
                    setHoveredIso((curr) => (curr === cell.isoDate ? null : curr))
                  }}
                  onClick={() => {
                    if (!isFuture) setPinnedIso(cell.isoDate)
                  }}
                  className={`group flex min-h-[62px] w-full flex-col justify-between rounded-lg border p-1.5 text-left transition-all sm:min-h-[76px] sm:p-2 ${getIntensityClasses(
                    cell,
                    maxProfit,
                    maxLossAbs,
                  )} ${
                    isSelected && !isFuture
                      ? 'ring-2 ring-[#9fe870] ring-offset-1 ring-offset-[#13171e]'
                      : isToday
                        ? 'ring-1 ring-[#9fe870]/60'
                        : ''
                  }`}
                >
                  <div className="flex items-center justify-between gap-1">
                    <span
                      className={`tabular-nums font-mono text-[11px] font-semibold sm:text-xs ${
                        isToday ? 'text-[#9fe870]' : ''
                      }`}
                    >
                      {cell.dayOfMonth}
                    </span>
                    {isToday ? (
                      <span className="rounded bg-[#9fe870]/20 px-1 py-0.5 text-[9px] font-semibold uppercase tracking-wide text-[#9fe870]">
                        Today
                      </span>
                    ) : cell.status === 'traded' && cell.netPnl === 0 ? (
                      <span className="hidden rounded bg-sky-500/20 px-1 py-0.5 text-[9px] font-semibold uppercase text-sky-300 sm:inline">
                        Even
                      </span>
                    ) : null}
                  </div>

                  <div className="mt-1">
                    {cell.status === 'traded' ? (
                      <>
                        <div className="tabular-nums truncate font-mono text-[11px] font-semibold sm:text-[13px]">
                          {cell.netPnl === 0
                            ? '$0.00'
                            : formatCompactUsd(cell.netPnl)}
                        </div>
                        <div className="tabular-nums text-[9px] opacity-80 sm:text-[10px]">
                          {cell.trades}
                          <span className="sm:hidden">t</span>
                          <span className="hidden sm:inline">
                            {cell.trades === 1 ? ' trade' : ' trades'}
                          </span>
                        </div>
                      </>
                    ) : cell.status === 'no_trades' ? (
                      <div className="text-[10px] text-slate-500">
                        <span className="sm:hidden">—</span>
                        <span className="hidden sm:inline">No trades</span>
                      </div>
                    ) : (
                      <div className="text-[10px] text-slate-600">—</div>
                    )}
                  </div>
                </button>

                {/* Premium Floating Hover / Focus Tooltip */}
                {isHovered && (
                  <div
                    role="tooltip"
                    className={`pointer-events-none absolute z-30 hidden w-64 rounded-xl border border-[#323c4c] bg-[#0f1217] p-3 text-xs shadow-2xl sm:block ${horizontalAlign} ${verticalAlign}`}
                  >
                    <div className="flex items-center justify-between border-b border-[#252c38] pb-2">
                      <div className="flex items-center gap-1.5 font-semibold text-slate-100">
                        <Calendar className="h-3.5 w-3.5 text-[#9fe870]" />
                        <span>{cell.dateLabel}</span>
                      </div>
                      <span className="rounded border border-[#252c38] bg-[#181d26] px-1.5 py-0.5 text-[9px] font-semibold uppercase text-slate-400">
                        DEMO DATA
                      </span>
                    </div>

                    {cell.status === 'no_trades' ? (
                      <div className="mt-2.5 space-y-1 text-[11px] text-slate-400">
                        <p className="font-medium text-slate-200">
                          No Trading Activity
                        </p>
                        <p>
                          0 simulated trades executed on this session day. Distinct from $0.00 breakeven activity.
                        </p>
                      </div>
                    ) : (
                      <dl className="mt-2 space-y-1.5 text-[11px]">
                        <div className="flex items-center justify-between">
                          <dt className="text-slate-400">Daily Net P&L</dt>
                          <dd
                            className={`tabular-nums font-mono font-semibold ${
                              cell.netPnl > 0
                                ? 'text-[#4ade80]'
                                : cell.netPnl < 0
                                  ? 'text-[#f87171]'
                                  : 'text-sky-300'
                            }`}
                          >
                            {cell.netPnl === 0
                              ? '$0.00 (Even)'
                              : formatCurrency(cell.netPnl, true)}
                          </dd>
                        </div>
                        <div className="flex items-center justify-between">
                          <dt className="text-slate-400">Total Trades</dt>
                          <dd className="tabular-nums font-mono text-slate-200">
                            {cell.trades}
                          </dd>
                        </div>
                        <div className="flex items-center justify-between">
                          <dt className="text-slate-400">Winning / Losing</dt>
                          <dd className="tabular-nums font-mono">
                            <span className="text-[#4ade80]">
                              {cell.winningTrades}W
                            </span>
                            <span className="text-slate-500"> / </span>
                            <span className="text-[#f87171]">
                              {cell.losingTrades}L
                            </span>
                          </dd>
                        </div>
                        <div className="flex items-center justify-between">
                          <dt className="text-slate-400">Win Rate</dt>
                          <dd className="tabular-nums font-mono text-slate-200">
                            {cell.winRatePct !== null
                              ? `${cell.winRatePct.toFixed(1)}%`
                              : '—'}
                          </dd>
                        </div>
                        <div className="flex items-center justify-between border-t border-[#202733] pt-1.5">
                          <dt className="text-slate-400">Trading Fees</dt>
                          <dd className="tabular-nums font-mono text-[#f87171]">
                            -{formatCurrency(cell.tradingFees)}
                          </dd>
                        </div>
                        <div className="flex items-center justify-between">
                          <dt className="text-slate-400">Funding Costs</dt>
                          <dd className="tabular-nums font-mono text-[#f87171]">
                            -{formatCurrency(cell.fundingCosts)}
                          </dd>
                        </div>
                      </dl>
                    )}
                  </div>
                )}
              </div>
            )
          })}

          {/* Trailing offset placeholders to complete final week */}
          {Array.from({ length: trailingEmptyCount }).map((_, idx) => (
            <div
              key={`trail-${selectedYear}-${selectedMonth}-${idx}`}
              aria-hidden="true"
              className="min-h-[62px] rounded-lg border border-dashed border-[#1a202a] bg-[#0d1015]/50 sm:min-h-[76px]"
            />
          ))}
        </div>

        {/* Intensity Scale Legend + Selected / Active Day Breakdown */}
        <div className="flex flex-col gap-3 border-t border-[#252c38] pt-3 lg:flex-row lg:items-center lg:justify-between">
          <div className="flex flex-wrap items-center gap-x-3 gap-y-1.5 text-[11px] text-slate-400">
            <span className="font-medium text-slate-300">Intensity:</span>
            <span className="inline-flex items-center gap-1">
              <span className="h-2.5 w-2.5 rounded-xs border border-[#ef4444]/75 bg-[#ef4444]/30" />
              Large Loss
            </span>
            <span className="inline-flex items-center gap-1">
              <span className="h-2.5 w-2.5 rounded-xs border border-[#ef4444]/45 bg-[#ef4444]/16" />
              Mod Loss
            </span>
            <span className="inline-flex items-center gap-1">
              <span className="h-2.5 w-2.5 rounded-xs border border-[#ef4444]/25 bg-[#231215]" />
              Small Loss
            </span>
            <span className="inline-flex items-center gap-1">
              <span className="h-2.5 w-2.5 rounded-xs border border-[#252c38] bg-[#161b23]" />
              No Trades
            </span>
            <span className="inline-flex items-center gap-1">
              <span className="h-2.5 w-2.5 rounded-xs border border-sky-400/35 bg-sky-500/10" />
              $0.00 Even
            </span>
            <span className="inline-flex items-center gap-1">
              <span className="h-2.5 w-2.5 rounded-xs border border-[#22c55e]/25 bg-[#102218]" />
              Small Profit
            </span>
            <span className="inline-flex items-center gap-1">
              <span className="h-2.5 w-2.5 rounded-xs border border-[#22c55e]/45 bg-[#22c55e]/16" />
              Mod Profit
            </span>
            <span className="inline-flex items-center gap-1">
              <span className="h-2.5 w-2.5 rounded-xs border border-[#22c55e]/75 bg-[#22c55e]/30" />
              Strong Profit
            </span>
            <span className="inline-flex items-center gap-1">
              <span className="h-2.5 w-2.5 rounded-xs border border-[#1a202a] bg-[#0d1015]" />
              Future
            </span>
          </div>
        </div>

        {/* Click-Pinned / Hovered Complete Daily Details Strip (Desktop, Tablet & Mobile) */}
        {activeInspectionDay && (
          <div className="rounded-xl border border-[#252c38] bg-[#161b23] p-3 text-xs">
            {activeInspectionDay.status === 'future' ? (
              <div className="flex flex-wrap items-center justify-between gap-2 text-slate-400">
                <span>
                  No trading activity recorded for future month ({MONTH_FULL_NAMES[selectedMonth]} {selectedYear}).
                </span>
                <span className="text-[11px] uppercase tracking-wider text-slate-500">
                  DEMO DATA
                </span>
              </div>
            ) : (
              <div className="grid grid-cols-2 gap-3 sm:grid-cols-4 lg:grid-cols-8">
                <div>
                  <div className="text-[10px] uppercase tracking-wider text-slate-500">
                    Date
                  </div>
                  <div className="mt-0.5 font-mono font-semibold text-slate-100">
                    {activeInspectionDay.dateLabel}
                  </div>
                </div>

                <div>
                  <div className="text-[10px] uppercase tracking-wider text-slate-500">
                    Daily Net P&L
                  </div>
                  <div
                    className={`tabular-nums mt-0.5 font-mono font-semibold ${
                      activeInspectionDay.status === 'no_trades'
                        ? 'text-slate-400'
                        : activeInspectionDay.netPnl > 0
                          ? 'text-[#4ade80]'
                          : activeInspectionDay.netPnl < 0
                            ? 'text-[#f87171]'
                            : 'text-sky-300'
                    }`}
                  >
                    {activeInspectionDay.status === 'no_trades'
                      ? 'No trades'
                      : activeInspectionDay.netPnl === 0
                        ? '$0.00 (Even)'
                        : formatCurrency(activeInspectionDay.netPnl, true)}
                  </div>
                </div>

                <div>
                  <div className="text-[10px] uppercase tracking-wider text-slate-500">
                    Trades
                  </div>
                  <div className="tabular-nums mt-0.5 font-mono font-medium text-slate-200">
                    {activeInspectionDay.trades}
                  </div>
                </div>

                <div>
                  <div className="text-[10px] uppercase tracking-wider text-slate-500">
                    Winning
                  </div>
                  <div className="tabular-nums mt-0.5 font-mono font-medium text-[#4ade80]">
                    {activeInspectionDay.status === 'no_trades'
                      ? '—'
                      : activeInspectionDay.winningTrades}
                  </div>
                </div>

                <div>
                  <div className="text-[10px] uppercase tracking-wider text-slate-500">
                    Losing
                  </div>
                  <div className="tabular-nums mt-0.5 font-mono font-medium text-[#f87171]">
                    {activeInspectionDay.status === 'no_trades'
                      ? '—'
                      : activeInspectionDay.losingTrades}
                  </div>
                </div>

                <div>
                  <div className="text-[10px] uppercase tracking-wider text-slate-500">
                    Win Rate
                  </div>
                  <div className="tabular-nums mt-0.5 font-mono font-medium text-slate-200">
                    {activeInspectionDay.winRatePct !== null
                      ? `${activeInspectionDay.winRatePct.toFixed(1)}%`
                      : '—'}
                  </div>
                </div>

                <div>
                  <div className="text-[10px] uppercase tracking-wider text-slate-500">
                    Trading Fees
                  </div>
                  <div className="tabular-nums mt-0.5 font-mono font-medium text-[#f87171]">
                    {activeInspectionDay.status === 'no_trades'
                      ? '—'
                      : `-${formatCurrency(activeInspectionDay.tradingFees)}`}
                  </div>
                </div>

                <div>
                  <div className="text-[10px] uppercase tracking-wider text-slate-500">
                    Funding Costs
                  </div>
                  <div className="tabular-nums mt-0.5 font-mono font-medium text-[#f87171]">
                    {activeInspectionDay.status === 'no_trades'
                      ? '—'
                      : `-${formatCurrency(activeInspectionDay.fundingCosts)}`}
                  </div>
                </div>
              </div>
            )}
          </div>
        )}
      </div>
    </ChartCard>
  )
}
