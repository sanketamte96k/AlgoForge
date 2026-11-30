import { AlertCircle, Info, MinusCircle } from 'lucide-react'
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
  AssetProfitContributionItem,
  CapitalAllocationItem,
  OverviewBreakdownMode,
  ProfitContributionSummary,
} from '../../types/trading'
import {
  CHART_AXIS_COLOR,
  CHART_GRID_COLOR,
  CHART_ZERO_LINE_COLOR,
  formatUsdAxisTick,
} from '../../utils/chartTheme'
import { formatCurrency } from '../../utils/formatters'
import { ChartCard } from '../ChartCard'

interface PortfolioBreakdownCardProps {
  allocationData: CapitalAllocationItem[]
  profitSummary: ProfitContributionSummary
}

interface CustomTooltipPayloadItem {
  payload?: CapitalAllocationItem | AssetProfitContributionItem
}

interface CustomTooltipProps {
  active?: boolean
  payload?: CustomTooltipPayloadItem[]
  mode: OverviewBreakdownMode
}

function BreakdownTooltip({ active, payload, mode }: CustomTooltipProps) {
  if (!active || !payload || payload.length === 0 || !payload[0]?.payload) {
    return null
  }

  if (mode === 'allocation') {
    const item = payload[0].payload as CapitalAllocationItem
    return (
      <div className="rounded-lg border border-[#323c4c] bg-[#0f1217] px-3 py-2 text-xs text-slate-100 shadow-lg">
        <div className="flex items-center gap-1.5 font-semibold">
          <span
            className="h-2 w-2 rounded-sm"
            style={{ backgroundColor: item.color }}
          />
          <span>
            {item.asset} • {item.name}
          </span>
        </div>
        <div className="mt-1 space-y-0.5 text-[11px] text-slate-300">
          <div className="flex justify-between gap-4">
            <span className="text-slate-400">Allocated Capital:</span>
            <span className="tabular-nums font-mono font-medium text-slate-100">
              {formatCurrency(item.allocatedUsd)}
            </span>
          </div>
          <div className="flex justify-between gap-4">
            <span className="text-slate-400">Portfolio Weight:</span>
            <span className="tabular-nums font-mono font-semibold text-[#9fe870]">
              {item.allocationPct}%
            </span>
          </div>
        </div>
      </div>
    )
  }

  const item = payload[0].payload as AssetProfitContributionItem
  const netTone =
    item.netProfit > 0
      ? 'text-[#4ade80]'
      : item.netProfit < 0
        ? 'text-[#f87171]'
        : 'text-slate-300'

  return (
    <div className="rounded-lg border border-[#323c4c] bg-[#0f1217] px-3 py-2 text-xs text-slate-100 shadow-lg">
      <div className="flex items-center gap-1.5 font-semibold">
        <span
          className="h-2 w-2 rounded-sm"
          style={{
            backgroundColor: item.netProfit < 0 ? '#ef4444' : item.color,
          }}
        />
        <span>
          {item.asset} • {item.name}
        </span>
      </div>
      <div className="mt-1 space-y-0.5 text-[11px]">
        <div className="flex justify-between gap-4">
          <span className="text-slate-400">Net Profit:</span>
          <span className={`tabular-nums font-mono font-semibold ${netTone}`}>
            {formatCurrency(item.netProfit, item.netProfit !== 0)}
          </span>
        </div>
        <div className="flex justify-between gap-4">
          <span className="text-slate-400">Contribution:</span>
          <span className={`tabular-nums font-mono font-semibold ${netTone}`}>
            {item.contributionPct.toFixed(1)}%
          </span>
        </div>
        <div className="flex justify-between gap-4 text-slate-400">
          <span>Gross P&L:</span>
          <span className="tabular-nums font-mono text-slate-200">
            {formatCurrency(item.grossPnl, item.grossPnl !== 0)}
          </span>
        </div>
        <div className="flex justify-between gap-4 text-slate-400">
          <span>Fees & Funding:</span>
          <span className="tabular-nums font-mono text-[#f87171]">
            -{formatCurrency(item.feesAndFundingUsd)}
          </span>
        </div>
      </div>
    </div>
  )
}

export function PortfolioBreakdownCard({
  allocationData,
  profitSummary,
}: PortfolioBreakdownCardProps) {
  const [mode, setMode] = useState<OverviewBreakdownMode>('allocation')

  const isAllocation = mode === 'allocation'
  const cardTitle = isAllocation ? 'Capital Allocation' : 'Profit Contribution'
  const cardSubtitle = isAllocation
    ? 'BTC, ETH & PAXG target weights'
    : 'Net trading profit after fees & funding'

  return (
    <ChartCard
      title={cardTitle}
      subtitle={cardSubtitle}
      badge="DEMO DATA"
      className="xl:col-span-3"
    >
      <div className="flex h-full flex-col justify-between gap-3">
        {/* Segmented Mode Selector */}
        <div
          role="tablist"
          aria-label="Portfolio chart visualization mode"
          className="grid grid-cols-2 rounded-lg border border-[#252c38] bg-[#0b0d10] p-0.5 text-[11px]"
        >
          <button
            type="button"
            role="tab"
            aria-selected={isAllocation}
            onClick={() => setMode('allocation')}
            className={`rounded-md px-2 py-1.5 font-medium transition-colors ${
              isAllocation
                ? 'bg-[#9fe870]/15 text-[#9fe870] shadow-xs'
                : 'text-slate-400 hover:text-slate-200'
            }`}
          >
            Capital Allocation
          </button>
          <button
            type="button"
            role="tab"
            aria-selected={!isAllocation}
            onClick={() => setMode('profit')}
            className={`rounded-md px-2 py-1.5 font-medium transition-colors ${
              !isAllocation
                ? 'bg-[#9fe870]/15 text-[#9fe870] shadow-xs'
                : 'text-slate-400 hover:text-slate-200'
            }`}
          >
            Profit Contribution
          </button>
        </div>

        {/* Visualization Slot — preserves existing h-52 sm:h-56 dimensions */}
        {isAllocation ? (
          <div className="h-52 w-full sm:h-56">
            <ResponsiveContainer width="100%" height="100%">
              <PieChart>
                <Pie
                  data={allocationData}
                  dataKey="allocationPct"
                  nameKey="asset"
                  cx="50%"
                  cy="50%"
                  innerRadius={56}
                  outerRadius={82}
                  paddingAngle={3}
                  stroke="#13171e"
                  strokeWidth={2}
                >
                  {allocationData.map((entry) => (
                    <Cell key={entry.asset} fill={entry.color} />
                  ))}
                </Pie>
                <Tooltip content={<BreakdownTooltip mode="allocation" />} />
              </PieChart>
            </ResponsiveContainer>
          </div>
        ) : profitSummary.viewKind === 'pie' ? (
          <div className="h-52 w-full sm:h-56">
            <ResponsiveContainer width="100%" height="100%">
              <PieChart>
                <Pie
                  data={profitSummary.pieData}
                  dataKey="netProfit"
                  nameKey="asset"
                  cx="50%"
                  cy="50%"
                  innerRadius={56}
                  outerRadius={82}
                  paddingAngle={3}
                  stroke="#13171e"
                  strokeWidth={2}
                >
                  {profitSummary.pieData.map((entry) => (
                    <Cell key={entry.asset} fill={entry.color} />
                  ))}
                </Pie>
                <Tooltip content={<BreakdownTooltip mode="profit" />} />
              </PieChart>
            </ResponsiveContainer>
          </div>
        ) : profitSummary.viewKind === 'signed_bar' ? (
          <div className="flex h-52 w-full flex-col justify-between sm:h-56">
            <div className="flex items-center gap-1.5 rounded-md border border-amber-500/30 bg-amber-500/10 px-2 py-1 text-[10px] text-amber-200">
              <Info className="h-3 w-3 shrink-0 text-amber-400" aria-hidden="true" />
              <span>Losses present — signed net P&amp;L bars shown instead of pie slices.</span>
            </div>
            <div className="min-h-0 flex-1 w-full pt-1">
              <ResponsiveContainer width="100%" height="100%">
                <BarChart
                  data={profitSummary.items}
                  margin={{ top: 8, right: 8, left: -6, bottom: 0 }}
                >
                  <CartesianGrid
                    stroke={CHART_GRID_COLOR}
                    strokeDasharray="3 3"
                    vertical={false}
                  />
                  <XAxis
                    dataKey="asset"
                    stroke={CHART_AXIS_COLOR}
                    fontSize={11}
                    tickLine={false}
                    axisLine={false}
                  />
                  <YAxis
                    width={48}
                    stroke={CHART_AXIS_COLOR}
                    fontSize={10}
                    tickLine={false}
                    axisLine={false}
                    tickFormatter={formatUsdAxisTick}
                  />
                  <ReferenceLine y={0} stroke={CHART_ZERO_LINE_COLOR} />
                  <Tooltip
                    cursor={{ fill: 'rgba(148, 163, 184, 0.06)' }}
                    content={<BreakdownTooltip mode="profit" />}
                  />
                  <Bar dataKey="netProfit" radius={[4, 4, 4, 4]}>
                    {profitSummary.items.map((entry) => (
                      <Cell
                        key={entry.asset}
                        fill={entry.netProfit < 0 ? '#ef4444' : entry.color}
                      />
                    ))}
                  </Bar>
                </BarChart>
              </ResponsiveContainer>
            </div>
          </div>
        ) : profitSummary.viewKind === 'zero' ? (
          <div className="flex h-52 w-full flex-col items-center justify-center rounded-lg border border-dashed border-[#252c38] bg-[#10141a] px-4 text-center sm:h-56">
            <MinusCircle className="h-7 w-7 text-slate-500" aria-hidden="true" />
            <p className="mt-2 text-xs font-semibold text-slate-200">
              $0.00 Net Trading Profit
            </p>
            <p className="mt-1 text-[11px] text-slate-400">
              {profitSummary.percentageBasisNote}
            </p>
          </div>
        ) : (
          <div className="flex h-52 w-full flex-col items-center justify-center rounded-lg border border-dashed border-[#252c38] bg-[#10141a] px-4 text-center sm:h-56">
            <AlertCircle className="h-7 w-7 text-slate-500" aria-hidden="true" />
            <p className="mt-2 text-xs font-semibold text-slate-200">
              Per-Asset Profit Unavailable
            </p>
            <p className="mt-1 text-[11px] text-slate-400">
              {profitSummary.unavailableReason ??
                'Simulated per-asset profit records are unavailable.'}
            </p>
          </div>
        )}

        {/* Legend & Breakdown List */}
        {isAllocation ? (
          <ul className="space-y-2 border-t border-[#252c38] pt-3">
            {allocationData.map((item) => (
              <li
                key={item.asset}
                className="flex items-center justify-between text-xs"
              >
                <div className="flex min-w-0 items-center gap-2">
                  <span
                    className="h-2.5 w-2.5 shrink-0 rounded-sm"
                    style={{ backgroundColor: item.color }}
                    aria-hidden="true"
                  />
                  <span className="font-semibold text-slate-200">{item.asset}</span>
                  <span className="truncate text-slate-400">{item.name}</span>
                </div>
                <div className="tabular-nums flex shrink-0 items-center gap-2.5">
                  <span className="text-slate-400">
                    {formatCurrency(item.allocatedUsd)}
                  </span>
                  <span className="w-8 text-right font-semibold text-slate-100">
                    {item.allocationPct}%
                  </span>
                </div>
              </li>
            ))}
          </ul>
        ) : profitSummary.viewKind === 'unavailable' ? (
          <div className="border-t border-[#252c38] pt-3 text-[11px] text-slate-500">
            No simulated asset profit breakdown available.
          </div>
        ) : (
          <div className="space-y-2 border-t border-[#252c38] pt-3">
            <ul className="space-y-2">
              {profitSummary.items.map((item) => {
                const profitColor =
                  item.netProfit > 0
                    ? 'text-[#4ade80]'
                    : item.netProfit < 0
                      ? 'text-[#f87171]'
                      : 'text-slate-400'
                const pctText = `${item.contributionPct.toFixed(1)}%`

                return (
                  <li
                    key={item.asset}
                    className="flex items-center justify-between text-xs"
                  >
                    <div className="flex min-w-0 items-center gap-2">
                      <span
                        className="h-2.5 w-2.5 shrink-0 rounded-sm"
                        style={{
                          backgroundColor:
                            item.netProfit < 0 ? '#ef4444' : item.color,
                        }}
                        aria-hidden="true"
                      />
                      <span className="font-semibold text-slate-200">
                        {item.asset}
                      </span>
                      <span className="truncate text-slate-400">{item.name}</span>
                    </div>
                    <div className="tabular-nums flex shrink-0 items-center gap-2.5">
                      <span className={`font-medium ${profitColor}`}>
                        {formatCurrency(item.netProfit, item.netProfit !== 0)}
                      </span>
                      <span className="w-11 text-right font-semibold text-slate-100">
                        {pctText}
                      </span>
                    </div>
                  </li>
                )
              })}
            </ul>

            <div className="flex flex-wrap items-center justify-between gap-1 border-t border-[#202733] pt-2 text-[10px] text-slate-400">
              <span>
                Net P&amp;L (after -{formatCurrency(profitSummary.totalFeesAndFundingUsd)} fees):
              </span>
              <span
                className={`tabular-nums font-mono font-semibold ${
                  profitSummary.totalNetProfit > 0
                    ? 'text-[#4ade80]'
                    : profitSummary.totalNetProfit < 0
                      ? 'text-[#f87171]'
                      : 'text-slate-300'
                }`}
              >
                {formatCurrency(
                  profitSummary.totalNetProfit,
                  profitSummary.totalNetProfit !== 0,
                )}
              </span>
            </div>
          </div>
        )}
      </div>
    </ChartCard>
  )
}
