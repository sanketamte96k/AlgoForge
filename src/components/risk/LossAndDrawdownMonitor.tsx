import { AlertTriangle } from 'lucide-react'
import {
  Area,
  AreaChart,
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
import { DEMO_RISK_DAILY_HISTORY } from '../../services/mockRiskCenterData'
import type { RiskPolicyConfig } from '../../types/riskCenter'
import { formatCurrency } from '../../utils/formatters'
import { ChartCard } from '../ChartCard'
import { NetPnlChart } from '../NetPnlChart'

interface LossAndDrawdownMonitorProps {
  policy: RiskPolicyConfig
}

export function LossAndDrawdownMonitor({
  policy,
}: LossAndDrawdownMonitorProps) {
  const latest = DEMO_RISK_DAILY_HISTORY[DEMO_RISK_DAILY_HISTORY.length - 1]
  const currentDailyLossPct = Math.abs(Math.min(0, latest.dailyNetPnlPct))
  const dailyRiskUtilPct = Math.min(
    100,
    Number(((currentDailyLossPct / Math.max(0.1, policy.dailyLossLimitPct)) * 100).toFixed(1)),
  )
  const emergencyUtilPct = Math.min(
    100,
    Number(((currentDailyLossPct / Math.max(0.1, policy.emergencyLossThresholdPct)) * 100).toFixed(1)),
  )

  return (
    <div className="space-y-6">
      {/* Daily Risk Utilization & Emergency Threshold Indicator */}
      <div className="grid gap-4 md:grid-cols-2">
        <div className="rounded-xl border border-[#252c38] bg-[#13171e] p-4 text-xs">
          <div className="flex items-center justify-between">
            <span className="font-semibold text-slate-200">
              Daily Risk Utilization (vs -{policy.dailyLossLimitPct}% Daily Limit)
            </span>
            <span className="tabular-nums font-mono font-semibold text-amber-300">
              {dailyRiskUtilPct}% used (-{currentDailyLossPct.toFixed(2)}%)
            </span>
          </div>
          <div className="mt-2.5 h-2.5 w-full overflow-hidden rounded-full bg-[#0b0d10]">
            <div
              className={`h-full rounded-full ${
                dailyRiskUtilPct >= 80
                  ? 'bg-[#ef4444]'
                  : dailyRiskUtilPct >= 50
                    ? 'bg-amber-400'
                    : 'bg-[#9fe870]'
              }`}
              style={{ width: `${dailyRiskUtilPct}%` }}
            />
          </div>
          <p className="mt-2 text-[11px] text-slate-500">
            SIMULATED DEMO DATA • Daily Net P&L: {formatCurrency(latest.dailyNetPnl, true)}
          </p>
        </div>

        <div className="rounded-xl border border-[#ef4444]/30 bg-[#161114] p-4 text-xs">
          <div className="flex items-center justify-between">
            <div className="flex items-center gap-2 font-semibold text-[#fca5a5]">
              <AlertTriangle className="h-4 w-4 text-[#ef4444]" />
              <span>
                Emergency Loss Threshold Indicator (-{policy.emergencyLossThresholdPct}%)
              </span>
            </div>
            <span className="tabular-nums font-mono font-semibold text-[#f87171]">
              {emergencyUtilPct}% of emergency cap
            </span>
          </div>
          <div className="mt-2.5 h-2.5 w-full overflow-hidden rounded-full bg-[#0b0d10]">
            <div
              className="h-full rounded-full bg-[#ef4444]"
              style={{ width: `${emergencyUtilPct}%` }}
            />
          </div>
          <p className="mt-2 text-[11px] text-slate-400">
            SIMULATED DEMO DATA • Triggers emergency lock & pending order cancellation if breached.
          </p>
        </div>
      </div>

      {/* Recharts Net P&L, Drawdown, and Equity History Graphs */}
      <div className="grid gap-3.5 sm:gap-4 xl:grid-cols-12">
        <ChartCard
          title="Daily Net P&L (%) vs Daily Loss Limit"
          subtitle={`Daily loss cap at -${policy.dailyLossLimitPct}% and emergency threshold at -${policy.emergencyLossThresholdPct}%`}
          badge="SIMULATED DEMO DATA"
          className="xl:col-span-4"
        >
          <div className="h-64 w-full sm:h-72">
            <ResponsiveContainer width="100%" height="100%">
              <BarChart
                data={DEMO_RISK_DAILY_HISTORY}
                margin={{ top: 10, right: 12, left: 2, bottom: 2 }}
              >
                <CartesianGrid stroke="#202733" strokeDasharray="3 3" vertical={false} />
                <XAxis
                  dataKey="date"
                  stroke="#64748b"
                  fontSize={10}
                  tickLine={false}
                  axisLine={false}
                />
                <YAxis
                  width={44}
                  stroke="#64748b"
                  fontSize={11}
                  tickLine={false}
                  axisLine={false}
                  domain={[-Math.max(4, policy.emergencyLossThresholdPct + 0.5), 2]}
                  tickFormatter={(v: number) => `${v}%`}
                />
                <ReferenceLine y={0} stroke="#323c4c" />
                <ReferenceLine
                  y={-policy.dailyLossLimitPct}
                  stroke="#f59e0b"
                  strokeDasharray="3 3"
                />
                <ReferenceLine
                  y={-policy.emergencyLossThresholdPct}
                  stroke="#ef4444"
                  strokeDasharray="3 3"
                />
                <Tooltip
                  cursor={{ fill: 'rgba(148, 163, 184, 0.06)' }}
                  contentStyle={{
                    backgroundColor: '#0f1217',
                    borderColor: '#323c4c',
                    borderRadius: '8px',
                    fontSize: '12px',
                    color: '#f1f5f9',
                  }}
                  formatter={(val) => [`${Number(val).toFixed(2)}%`, 'Daily Net P&L (Demo)']}
                />
                <Bar dataKey="dailyNetPnlPct" radius={[4, 4, 0, 0]}>
                  {DEMO_RISK_DAILY_HISTORY.map((pt) => (
                    <Cell
                      key={pt.date}
                      fill={pt.dailyNetPnlPct >= 0 ? '#22c55e' : '#ef4444'}
                    />
                  ))}
                </Bar>
              </BarChart>
            </ResponsiveContainer>
          </div>
        </ChartCard>

        <ChartCard
          title="Current Drawdown vs Maximum Drawdown Limit"
          subtitle={`Configured simulated max drawdown ceiling: -${policy.maxDrawdownPct}%`}
          badge="SIMULATED DEMO DATA"
          className="xl:col-span-4"
        >
          <div className="h-64 w-full sm:h-72">
            <ResponsiveContainer width="100%" height="100%">
              <AreaChart
                data={DEMO_RISK_DAILY_HISTORY}
                margin={{ top: 10, right: 12, left: 2, bottom: 2 }}
              >
                <defs>
                  <linearGradient id="riskDdGrad" x1="0" y1="0" x2="0" y2="1">
                    <stop offset="5%" stopColor="#ef4444" stopOpacity={0.05} />
                    <stop offset="95%" stopColor="#ef4444" stopOpacity={0.28} />
                  </linearGradient>
                </defs>
                <CartesianGrid stroke="#202733" strokeDasharray="3 3" vertical={false} />
                <XAxis
                  dataKey="date"
                  stroke="#64748b"
                  fontSize={10}
                  tickLine={false}
                  axisLine={false}
                />
                <YAxis
                  width={44}
                  stroke="#64748b"
                  fontSize={11}
                  tickLine={false}
                  axisLine={false}
                  domain={[-Math.max(5, policy.maxDrawdownPct + 1), 0]}
                  tickFormatter={(v: number) => `${v}%`}
                />
                <ReferenceLine y={0} stroke="#323c4c" />
                <ReferenceLine
                  y={-policy.maxDrawdownPct}
                  stroke="#ef4444"
                  strokeDasharray="3 3"
                />
                <Tooltip
                  cursor={{ stroke: '#323c4c', strokeDasharray: '3 3' }}
                  contentStyle={{
                    backgroundColor: '#0f1217',
                    borderColor: '#323c4c',
                    borderRadius: '8px',
                    fontSize: '12px',
                    color: '#f1f5f9',
                  }}
                  formatter={(val) => [`${Number(val).toFixed(2)}%`, 'Drawdown (Demo)']}
                />
                <Area
                  type="monotone"
                  dataKey="drawdownPct"
                  stroke="#ef4444"
                  strokeWidth={2}
                  fill="url(#riskDdGrad)"
                />
              </AreaChart>
            </ResponsiveContainer>
          </div>
        </ChartCard>

        <ChartCard
          title="Portfolio Cumulative Net P&L History"
          subtitle={`Simulated portfolio equity: ${formatCurrency(latest.portfolioEquity)}`}
          badge="SIMULATED DEMO DATA"
          className="xl:col-span-4"
        >
          <NetPnlChart
            data={DEMO_RISK_DAILY_HISTORY.map((pt) => ({
              date: pt.date,
              netPnl: pt.cumulativeNetPnl,
            }))}
            strokeColor="#9fe870"
            heightClassName="h-64 sm:h-72"
            tooltipLabel="Cumulative Net P&L (Demo)"
          />
        </ChartCard>
      </div>
    </div>
  )
}
