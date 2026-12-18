import { Calendar, ChevronLeft, ChevronRight, Info, RotateCcw } from 'lucide-react'
import { useMemo, useState } from 'react'
import type { DailyPnlResponse } from '../../types/backendDomain'
import {
  formatCurrencyAmount,
  formatInr,
  sumDecimalValues,
  toChartNumber,
} from '../../utils/formatters'
import { ChartCard } from '../ChartCard'

const WEEKDAYS = ['Mon', 'Tue', 'Wed', 'Thu', 'Fri', 'Sat', 'Sun'] as const
const MONTH_NAMES = [
  'January',
  'February',
  'March',
  'April',
  'May',
  'June',
  'July',
  'August',
  'September',
  'October',
  'November',
  'December',
] as const

interface HeatmapCell {
  isoDate: string
  dayOfMonth: number
  status: 'traded' | 'no_trades' | 'future'
  netPnl: number
  rawDailyNetPnl: string
  record: DailyPnlResponse | null
}

function getMondayStartOffset(year: number, monthIndex: number): number {
  const jsDay = new Date(year, monthIndex, 1).getDay()
  return (jsDay + 6) % 7
}

function formatCompactInr(amount: number): string {
  const abs = Math.abs(amount)
  const sign = amount > 0 ? '+' : amount < 0 ? '-' : ''
  if (abs >= 1000) {
    return `${sign}₹${(abs / 1000).toFixed(1)}k`
  }
  return `${sign}₹${abs.toFixed(0)}`
}

function getIntensityClasses(
  cell: HeatmapCell,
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

interface MonthlyPnlHeatmapProps {
  dailyRecords: DailyPnlResponse[]
  currency?: string
}

export function MonthlyPnlHeatmap({
  dailyRecords,
  currency = 'INR',
}: MonthlyPnlHeatmapProps) {
  const [today] = useState(() => new Date())
  const todayYear = today.getFullYear()
  const todayMonth = today.getMonth()
  const todayDay = today.getDate()
  const todayIso = `${todayYear}-${String(todayMonth + 1).padStart(2, '0')}-${String(todayDay).padStart(2, '0')}`

  const yearOptions = useMemo(
    () => [todayYear - 2, todayYear - 1, todayYear, todayYear + 1],
    [todayYear],
  )

  const [selectedYear, setSelectedYear] = useState(todayYear)
  const [selectedMonth, setSelectedMonth] = useState(todayMonth)
  const [selectedIso, setSelectedIso] = useState<string | null>(todayIso)

  const recordByDate = useMemo(() => {
    const map = new Map<string, DailyPnlResponse>()
    for (const rec of dailyRecords) {
      map.set(rec.pnlDateIst, rec)
    }
    return map
  }, [dailyRecords])

  const cells = useMemo<HeatmapCell[]>(() => {
    const daysInMonth = new Date(selectedYear, selectedMonth + 1, 0).getDate()
    const result: HeatmapCell[] = []
    for (let day = 1; day <= daysInMonth; day += 1) {
      const isoDate = `${selectedYear}-${String(selectedMonth + 1).padStart(2, '0')}-${String(day).padStart(2, '0')}`
      const rec = recordByDate.get(isoDate) ?? null
      const isFuture = isoDate > todayIso
      if (isFuture) {
        result.push({
          isoDate,
          dayOfMonth: day,
          status: 'future',
          netPnl: 0,
          rawDailyNetPnl: '0.00',
          record: rec,
        })
        continue
      }
      if (rec && rec.dayStatus === 'TRADED') {
        result.push({
          isoDate,
          dayOfMonth: day,
          status: 'traded',
          netPnl: toChartNumber(rec.dailyNetPnl),
          rawDailyNetPnl: String(rec.dailyNetPnl),
          record: rec,
        })
      } else {
        result.push({
          isoDate,
          dayOfMonth: day,
          status: 'no_trades',
          netPnl: 0,
          rawDailyNetPnl: '0.00',
          record: rec,
        })
      }
    }
    return result
  }, [selectedYear, selectedMonth, recordByDate, todayIso])

  const tradedCells = useMemo(
    () => cells.filter((c) => c.status === 'traded'),
    [cells],
  )

  const monthlyNetPnl = useMemo(
    () => sumDecimalValues(tradedCells.map((c) => c.rawDailyNetPnl)),
    [tradedCells],
  )

  const { maxProfit, maxLossAbs } = useMemo(() => {
    let maxP = 0
    let maxL = 0
    for (const cell of tradedCells) {
      if (cell.netPnl > maxP) maxP = cell.netPnl
      if (cell.netPnl < 0 && Math.abs(cell.netPnl) > maxL) maxL = Math.abs(cell.netPnl)
    }
    return { maxProfit: maxP, maxLossAbs: maxL }
  }, [tradedCells])

  const leadingEmptyCount = useMemo(
    () => getMondayStartOffset(selectedYear, selectedMonth),
    [selectedYear, selectedMonth],
  )

  const activeCell = useMemo(
    () =>
      cells.find((c) => c.isoDate === selectedIso) ??
      tradedCells[tradedCells.length - 1] ??
      cells.find((c) => c.status !== 'future') ??
      cells[0] ??
      null,
    [cells, selectedIso, tradedCells],
  )

  const goPrevMonth = () => {
    if (selectedMonth === 0) {
      setSelectedYear((y) => Math.max(yearOptions[0], y - 1))
      setSelectedMonth(11)
    } else {
      setSelectedMonth((m) => m - 1)
    }
  }

  const goNextMonth = () => {
    if (selectedMonth === 11) {
      setSelectedYear((y) => Math.min(yearOptions[yearOptions.length - 1], y + 1))
      setSelectedMonth(0)
    } else {
      setSelectedMonth((m) => m + 1)
    }
  }

  return (
    <ChartCard
      title="Monthly Daily Net P&L Heatmap (IST)"
      subtitle={`Persisted daily net trading settlements in ${currency} (${MONTH_NAMES[selectedMonth]} ${selectedYear})`}
      badge={tradedCells.length > 0 ? 'PERSISTED HISTORY' : 'NO TRADING HISTORY'}
      action={
        <div className="flex flex-wrap items-center gap-1.5 text-xs">
          <button
            type="button"
            onClick={goPrevMonth}
            aria-label="Previous month"
            className="inline-flex h-7 w-7 items-center justify-center rounded-md border border-[#252c38] bg-[#161b23] text-slate-300 hover:border-[#323c4c] hover:text-white"
          >
            <ChevronLeft className="h-3.5 w-3.5" />
          </button>

          <select
            aria-label="Select heatmap month"
            value={selectedMonth}
            onChange={(e) => setSelectedMonth(Number(e.target.value))}
            className="h-7 rounded-md border border-[#252c38] bg-[#0b0d10] px-2 text-xs text-slate-200 outline-none focus:border-[#9fe870]"
          >
            {MONTH_NAMES.map((name, idx) => (
              <option key={name} value={idx}>
                {name}
              </option>
            ))}
          </select>

          <select
            aria-label="Select heatmap year"
            value={selectedYear}
            onChange={(e) => setSelectedYear(Number(e.target.value))}
            className="h-7 rounded-md border border-[#252c38] bg-[#0b0d10] px-2 font-mono text-xs text-slate-200 outline-none focus:border-[#9fe870]"
          >
            {yearOptions.map((y) => (
              <option key={y} value={y}>
                {y}
              </option>
            ))}
          </select>

          <button
            type="button"
            onClick={goNextMonth}
            aria-label="Next month"
            className="inline-flex h-7 w-7 items-center justify-center rounded-md border border-[#252c38] bg-[#161b23] text-slate-300 hover:border-[#323c4c] hover:text-white"
          >
            <ChevronRight className="h-3.5 w-3.5" />
          </button>

          <button
            type="button"
            onClick={() => {
              setSelectedYear(todayYear)
              setSelectedMonth(todayMonth)
              setSelectedIso(todayIso)
            }}
            className="inline-flex h-7 items-center gap-1 rounded-md border border-[#252c38] bg-[#161b23] px-2 text-[11px] text-slate-300 hover:border-[#9fe870]/45 hover:text-[#9fe870]"
          >
            <RotateCcw className="h-3 w-3" />
            Today
          </button>
        </div>
      }
    >
      <div className="space-y-4">
        {tradedCells.length === 0 && (
          <div className="flex items-center gap-2 rounded-lg border border-dashed border-[#252c38] bg-[#0b0d10]/70 px-3 py-2 text-xs text-slate-400">
            <Info className="h-3.5 w-3.5 shrink-0 text-slate-500" aria-hidden="true" />
            <span>
              No persisted daily P&amp;L settlements for {MONTH_NAMES[selectedMonth]} {selectedYear}. Calendar cells remain neutral until real paper or live settlements exist.
            </span>
          </div>
        )}

        <div className="grid grid-cols-7 gap-1.5 text-center text-[10px] font-semibold uppercase tracking-wider text-slate-500">
          {WEEKDAYS.map((day) => (
            <div key={day}>{day}</div>
          ))}
        </div>

        <div className="grid grid-cols-7 gap-1.5">
          {Array.from({ length: leadingEmptyCount }).map((_, idx) => (
            <div key={`pad-${idx}`} className="h-14 rounded-lg border border-transparent" />
          ))}

          {cells.map((cell) => {
            const isSelected = activeCell?.isoDate === cell.isoDate
            return (
              <button
                key={cell.isoDate}
                type="button"
                disabled={cell.status === 'future'}
                onClick={() => setSelectedIso(cell.isoDate)}
                className={`flex h-14 flex-col justify-between rounded-lg border p-1.5 text-left transition-colors ${getIntensityClasses(
                  cell,
                  maxProfit,
                  maxLossAbs,
                )} ${isSelected ? 'ring-1 ring-[#9fe870]' : ''}`}
              >
                <span className="font-mono text-[10px] leading-none">{cell.dayOfMonth}</span>
                <span className="truncate font-mono text-[10px] font-semibold leading-none">
                  {cell.status === 'traded'
                    ? formatCompactInr(cell.netPnl)
                    : cell.status === 'future'
                      ? '—'
                      : '0'}
                </span>
              </button>
            )
          })}
        </div>

        <div className="flex flex-wrap items-center justify-between gap-3 rounded-lg border border-[#252c38] bg-[#0b0d10] px-3.5 py-2.5 text-xs">
          <div className="flex items-center gap-2 text-slate-300">
            <Calendar className="h-3.5 w-3.5 text-[#9fe870]" />
            <span>
              {activeCell ? (
                <>
                  <strong className="font-mono text-slate-100">{activeCell.isoDate}</strong>
                  {' • '}
                  {activeCell.status === 'traded'
                    ? `Net P&L: ${formatCurrencyAmount(activeCell.rawDailyNetPnl, currency, true)}`
                    : activeCell.status === 'future'
                      ? 'Future trading day'
                      : 'No trades recorded'}
                </>
              ) : (
                'Select a day to inspect'
              )}
            </span>
          </div>
          <div className="font-mono text-slate-300">
            Month Total:{' '}
            <strong className="text-slate-100">
              {tradedCells.length > 0 ? formatInr(monthlyNetPnl, true) : '₹0.00'}
            </strong>{' '}
            ({tradedCells.length} active {tradedCells.length === 1 ? 'day' : 'days'})
          </div>
        </div>
      </div>
    </ChartCard>
  )
}
