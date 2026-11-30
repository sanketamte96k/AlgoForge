import { useMemo } from 'react'
import {
  Bar,
  BarChart,
  CartesianGrid,
  Cell,
  ReferenceLine,
  ResponsiveContainer,
  Tooltip,
  XAxis,
  YAxis,
} from 'recharts'
import {
  DEMO_HOLDING_DURATION_ANALYSIS,
  DEMO_POSITIONS_DAILY_PNL,
} from '../../services/mockPositionsData'
import type {
  ClosedPositionRecord,
  ManagedPosition,
} from '../../types/positions'
import { formatCurrency } from '../../utils/formatters'
import { ChartCard } from '../ChartCard'

interface PositionAnalyticsPanelProps {
  positions: ManagedPosition[]
  closedPositions: ClosedPositionRecord[]
}

export function PositionAnalyticsPanel({
  positions,
  closedPositions,
}: PositionAnalyticsPanelProps) {
  const analytics = useMemo(() => {
    const instrumentData = (['BTC', 'ETH', 'PAXG'] as const).map((inst) => {
      const openNet = positions
        .filter((p) => p.instrument === inst && p.status !== 'Closed')
        .reduce((s, p) => s + p.unrealizedNetPnl, 0)
      const closedNet = closedPositions
        .filter((c) => c.instrument === inst)
        .reduce((s, c) => s + c.finalNetPnl, 0)
      return {
        name: inst,
        netPnl: Number((openNet + closedNet).toFixed(2)),
      }
    })

    const strategyMap = new Map<string, number>()
    for (const p of positions) {
      if (p.status !== 'Closed') {
        strategyMap.set(
          p.strategyName,
          (strategyMap.get(p.strategyName) ?? 0) + p.unrealizedNetPnl,
        )
      }
    }
    for (const c of closedPositions) {
      strategyMap.set(
        c.strategyName,
        (strategyMap.get(c.strategyName) ?? 0) + c.finalNetPnl,
      )
    }
    const strategyData = Array.from(strategyMap.entries()).map(
      ([name, netPnl]) => ({
        name,
        netPnl: Number(netPnl.toFixed(2)),
      }),
    )

    const longShortData = (['Long', 'Short'] as const).map((dir) => {
      const openNet = positions
        .filter((p) => p.direction === dir && p.status !== 'Closed')
        .reduce((s, p) => s + p.unrealizedNetPnl, 0)
      const closedNet = closedPositions
        .filter((c) => c.direction === dir)
        .reduce((s, c) => s + c.finalNetPnl, 0)
      return {
        name: dir,
        netPnl: Number((openNet + closedNet).toFixed(2)),
      }
    })

    const modeData = (['Paper', 'Live Preview'] as const).map((mode) => {
      const openNet = positions
        .filter((p) => p.tradingMode === mode && p.status !== 'Closed')
        .reduce((s, p) => s + p.unrealizedNetPnl, 0)
      const closedNet = closedPositions
        .filter((c) => c.tradingMode === mode)
        .reduce((s, c) => s + c.finalNetPnl, 0)
      return {
        name: mode,
        netPnl: Number((openNet + closedNet).toFixed(2)),
      }
    })

    return {
      instrumentData,
      strategyData,
      longShortData,
      modeData,
    }
  }, [positions, closedPositions])

  const renderBarChart = (
    data: { name: string; netPnl: number }[],
    label: string,
  ) => (
    <div className="h-64 w-full sm:h-72">
      <ResponsiveContainer width="100%" height="100%">
        <BarChart data={data} margin={{ top: 10, right: 12, left: 2, bottom: 2 }}>
          <CartesianGrid stroke="#202733" strokeDasharray="3 3" vertical={false} />
          <XAxis
            dataKey="name"
            stroke="#64748b"
            fontSize={10}
            tickLine={false}
            axisLine={false}
          />
          <YAxis
            width={56}
            stroke="#64748b"
            fontSize={11}
            tickLine={false}
            axisLine={false}
            tickFormatter={(v: number) =>
              v < 0 ? `-$${Math.abs(v).toLocaleString('en-US')}` : `$${v.toLocaleString('en-US')}`
            }
          />
          <ReferenceLine y={0} stroke="#323c4c" />
          <Tooltip
            cursor={{ fill: 'rgba(148, 163, 184, 0.06)' }}
            contentStyle={{
              backgroundColor: '#0f1217',
              borderColor: '#323c4c',
              borderRadius: '8px',
              fontSize: '12px',
              color: '#f1f5f9',
            }}
            formatter={(val) => [formatCurrency(Number(val), true), `${label} (Demo)`]}
          />
          <Bar dataKey="netPnl" radius={[4, 4, 0, 0]}>
            {data.map((entry) => (
              <Cell
                key={entry.name}
                fill={entry.netPnl >= 0 ? '#9fe870' : '#ef4444'}
              />
            ))}
          </Bar>
        </BarChart>
      </ResponsiveContainer>
    </div>
  )

  return (
    <section className="space-y-6">
      <div className="flex flex-wrap items-center justify-between gap-2 border-b border-[#252c38] pb-3">
        <div>
          <h2 className="text-sm font-semibold text-slate-100">
            Position Performance Analytics
          </h2>
          <p className="text-xs text-slate-400">
            Recharts Net P&L and holding-duration attribution across open and closed simulated positions (SIMULATED DEMO DATA).
          </p>
        </div>
        <span className="rounded border border-[#252c38] bg-[#13171e] px-2 py-0.5 text-[10px] font-semibold uppercase tracking-wider text-slate-400">
          Net P&L Analytics Only
        </span>
      </div>

      <div className="grid gap-4 xl:grid-cols-12">
        <ChartCard
          title="Instrument-Wise Net P&L"
          subtitle="BTC, ETH & PAXG combined simulated net P&L"
          badge="SIMULATED DEMO DATA"
          className="xl:col-span-4"
        >
          {renderBarChart(analytics.instrumentData, 'Instrument Net P&L')}
        </ChartCard>

        <ChartCard
          title="Strategy-Wise Net P&L"
          subtitle="Net P&L attribution by strategy"
          badge="SIMULATED DEMO DATA"
          className="xl:col-span-4"
        >
          {renderBarChart(analytics.strategyData, 'Strategy Net P&L')}
        </ChartCard>

        <ChartCard
          title="Long vs Short Net P&L"
          subtitle="Directional net P&L attribution"
          badge="SIMULATED DEMO DATA"
          className="xl:col-span-4"
        >
          {renderBarChart(analytics.longShortData, 'Directional Net P&L')}
        </ChartCard>

        <ChartCard
          title="Paper vs Live Preview Net P&L"
          subtitle="Mode attribution (both simulated)"
          badge="SIMULATED DEMO DATA"
          className="xl:col-span-4"
        >
          {renderBarChart(analytics.modeData, 'Mode Net P&L')}
        </ChartCard>

        <ChartCard
          title="Daily Net P&L"
          subtitle="7-day simulated position net P&L"
          badge="SIMULATED DEMO DATA"
          className="xl:col-span-4"
        >
          {renderBarChart(
            DEMO_POSITIONS_DAILY_PNL.map((d) => ({
              name: d.date,
              netPnl: d.netPnl,
            })),
            'Daily Net P&L',
          )}
        </ChartCard>

        <ChartCard
          title="Holding-Duration Net P&L Analysis"
          subtitle="Simulated net P&L by holding time bucket"
          badge="SIMULATED DEMO DATA"
          className="xl:col-span-4"
        >
          {renderBarChart(
            DEMO_HOLDING_DURATION_ANALYSIS.map((b) => ({
              name: b.bucket,
              netPnl: b.netPnl,
            })),
            'Duration Net P&L',
          )}
        </ChartCard>
      </div>
    </section>
  )
}
