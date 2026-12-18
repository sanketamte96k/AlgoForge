import { Info } from 'lucide-react'
import { useState } from 'react'
import {
  Bar,
  BarChart,
  CartesianGrid,
  Cell,
  Pie,
  PieChart,
  ReferenceLine,
  ResponsiveContainer,
  Tooltip,
  XAxis,
  YAxis,
} from 'recharts'
import type {
  AssetAllocationResponse,
  PortfolioPositionSummaryResponse,
} from '../../types/backendDomain'
import {
  CHART_AXIS_COLOR,
  CHART_GRID_COLOR,
  CHART_ZERO_LINE_COLOR,
  formatInrAxisTick,
} from '../../utils/chartTheme'
import {
  formatCurrencyAmount,
  formatDecimalQuantity,
  toChartNumber,
} from '../../utils/formatters'
import { ChartCard } from '../ChartCard'

type BreakdownMode = 'allocation' | 'profit'

const PALETTE = ['#9fe870', '#38bdf8', '#f59e0b', '#a855f7', '#ec4899']

interface PortfolioBreakdownCardProps {
  allocations: AssetAllocationResponse[]
  positions: PortfolioPositionSummaryResponse[]
  currency?: string
}

export function PortfolioBreakdownCard({
  allocations,
  positions,
  currency = 'INR',
}: PortfolioBreakdownCardProps) {
  const [mode, setMode] = useState<BreakdownMode>('allocation')

  const allocationChartData = allocations.map((alloc, idx) => ({
    symbol: alloc.instrumentSymbol,
    allocated: toChartNumber(alloc.allocatedCapitalReporting),
    rawAllocated: alloc.allocatedCapitalReporting,
    weightPct: formatDecimalQuantity(alloc.targetWeightPct, 2),
    color: PALETTE[idx % PALETTE.length],
  }))

  const positionPnlData = positions.map((pos, idx) => ({
    symbol: pos.instrumentSymbol,
    netPnl: toChartNumber(pos.netPnlCumulative),
    rawNetPnl: pos.netPnlCumulative,
    color: PALETTE[idx % PALETTE.length],
  }))

  return (
    <ChartCard
      title="Portfolio Allocation & Position P&L"
      subtitle="Derived from persisted portfolio allocations and open position records"
      badge="PERSISTED LEDGER"
      className="xl:col-span-5"
      action={
        <div
          role="group"
          aria-label="Breakdown chart mode"
          className="inline-flex rounded-lg border border-[#252c38] bg-[#0b0d10] p-0.5 text-xs"
        >
          <button
            type="button"
            onClick={() => setMode('allocation')}
            className={`rounded-md px-2.5 py-1 font-medium ${
              mode === 'allocation'
                ? 'bg-[#9fe870]/15 text-[#9fe870]'
                : 'text-slate-400 hover:text-slate-200'
            }`}
          >
            Allocations
          </button>
          <button
            type="button"
            onClick={() => setMode('profit')}
            className={`rounded-md px-2.5 py-1 font-medium ${
              mode === 'profit'
                ? 'bg-[#9fe870]/15 text-[#9fe870]'
                : 'text-slate-400 hover:text-slate-200'
            }`}
          >
            Position P&amp;L
          </button>
        </div>
      }
    >
      {mode === 'allocation' ? (
        allocationChartData.length === 0 ? (
          <div className="flex h-64 flex-col items-center justify-center gap-2 rounded-xl border border-dashed border-[#252c38] bg-[#0b0d10]/60 px-6 text-center text-xs text-slate-400">
            <Info className="h-4 w-4 text-slate-500" aria-hidden="true" />
            <p>No asset allocations configured on this portfolio yet.</p>
          </div>
        ) : (
          <div className="space-y-4">
            <div className="h-52 w-full">
              <ResponsiveContainer width="100%" height="100%">
                <PieChart>
                  <Pie
                    data={allocationChartData}
                    dataKey="allocated"
                    nameKey="symbol"
                    innerRadius={52}
                    outerRadius={80}
                    paddingAngle={3}
                  >
                    {allocationChartData.map((entry) => (
                      <Cell key={entry.symbol} fill={entry.color} />
                    ))}
                  </Pie>
                  <Tooltip
                    formatter={(val) => [
                      formatCurrencyAmount(Number(val), currency),
                      'Allocated Capital',
                    ]}
                  />
                </PieChart>
              </ResponsiveContainer>
            </div>
            <ul className="space-y-1.5 text-xs">
              {allocationChartData.map((item) => (
                <li
                  key={item.symbol}
                  className="flex items-center justify-between rounded-lg border border-[#252c38] bg-[#0b0d10] px-3 py-2"
                >
                  <div className="flex items-center gap-2">
                    <span
                      className="h-2.5 w-2.5 rounded-sm"
                      style={{ backgroundColor: item.color }}
                    />
                    <span className="font-mono font-semibold text-slate-100">
                      {item.symbol}
                    </span>
                  </div>
                  <div className="flex items-center gap-3 font-mono">
                    <span className="text-slate-300">
                      {formatCurrencyAmount(item.rawAllocated, currency)}
                    </span>
                    <span className="text-[#9fe870]">{item.weightPct}%</span>
                  </div>
                </li>
              ))}
            </ul>
          </div>
        )
      ) : positionPnlData.length === 0 ? (
        <div className="flex h-64 flex-col items-center justify-center gap-2 rounded-xl border border-dashed border-[#252c38] bg-[#0b0d10]/60 px-6 text-center text-xs text-slate-400">
          <Info className="h-4 w-4 text-slate-500" aria-hidden="true" />
          <p>No open position P&amp;L records yet.</p>
        </div>
      ) : (
        <div className="h-64 w-full">
          <ResponsiveContainer width="100%" height="100%">
            <BarChart data={positionPnlData} margin={{ top: 10, right: 12, left: 6, bottom: 4 }}>
              <CartesianGrid stroke={CHART_GRID_COLOR} strokeDasharray="3 3" vertical={false} />
              <XAxis dataKey="symbol" stroke={CHART_AXIS_COLOR} fontSize={11} />
              <YAxis
                width={68}
                stroke={CHART_AXIS_COLOR}
                fontSize={11}
                tickFormatter={formatInrAxisTick}
              />
              <ReferenceLine y={0} stroke={CHART_ZERO_LINE_COLOR} />
              <Tooltip
                formatter={(val) => [
                  formatCurrencyAmount(Number(val), currency, true),
                  'Net P&L',
                ]}
              />
              <Bar dataKey="netPnl" radius={[4, 4, 0, 0]}>
                {positionPnlData.map((entry) => (
                  <Cell
                    key={entry.symbol}
                    fill={entry.netPnl < 0 ? '#ef4444' : '#9fe870'}
                  />
                ))}
              </Bar>
            </BarChart>
          </ResponsiveContainer>
        </div>
      )}
    </ChartCard>
  )
}
