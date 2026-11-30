import { AlertTriangle, ShieldAlert, ShieldCheck, WifiOff } from 'lucide-react'
import { useState } from 'react'
import { Cell, Pie, PieChart, ResponsiveContainer, Tooltip } from 'recharts'
import { formatCurrency } from '../../utils/formatters'
import { ChartCard } from '../ChartCard'

interface AllocationSlice {
  asset: 'BTC' | 'ETH' | 'PAXG'
  usd: number
  pct: number
  color: string
}

interface PaperPortfolioAndSafetyProps {
  initialCapital: number
  virtualEquity: number
  availableBalance: number
  usedMargin: number
  realizedPnl: number
  unrealizedPnl: number
  netPortfolioPnl: number
  allocation: AllocationSlice[]
  maxDailyLossPct: number
  maxDrawdownPct: number
  perTradeRiskPct: number
  maxLeverage: number
  staleMarketWarning: boolean
  emergencyStopped: boolean
  onToggleStaleWarning: () => void
  onEmergencyStop: () => void
  onResetEmergencyStop: () => void
}

export function PaperPortfolioAndSafety({
  initialCapital,
  virtualEquity,
  availableBalance,
  usedMargin,
  realizedPnl,
  unrealizedPnl,
  netPortfolioPnl,
  allocation,
  maxDailyLossPct,
  maxDrawdownPct,
  perTradeRiskPct,
  maxLeverage,
  staleMarketWarning,
  emergencyStopped,
  onToggleStaleWarning,
  onEmergencyStop,
  onResetEmergencyStop,
}: PaperPortfolioAndSafetyProps) {
  const [confirmEmergency, setConfirmEmergency] = useState(false)

  const exposurePct = Math.min(
    100,
    Number(((usedMargin / Math.max(1, virtualEquity)) * 100).toFixed(1)),
  )

  return (
    <section className="grid gap-4 xl:grid-cols-12">
      {/* Paper Portfolio & Asset Allocation */}
      <ChartCard
        title="Paper Portfolio & Allocation"
        subtitle="Virtual ledger and exposure across BTC, ETH & PAXG"
        badge="SIMULATED DEMO DATA"
        className="xl:col-span-6"
      >
        <div className="grid gap-4 md:grid-cols-12">
          <dl className="grid grid-cols-2 gap-2.5 text-xs md:col-span-7">
            <div className="rounded-lg border border-[#252c38] bg-[#181d26] p-2.5">
              <dt className="text-[11px] text-slate-500">Virtual Equity</dt>
              <dd className="tabular-nums mt-0.5 font-semibold text-slate-100">
                {formatCurrency(virtualEquity)}
              </dd>
            </div>
            <div className="rounded-lg border border-[#252c38] bg-[#181d26] p-2.5">
              <dt className="text-[11px] text-slate-500">Initial Capital</dt>
              <dd className="tabular-nums mt-0.5 font-semibold text-slate-200">
                {formatCurrency(initialCapital)}
              </dd>
            </div>
            <div className="rounded-lg border border-[#252c38] bg-[#181d26] p-2.5">
              <dt className="text-[11px] text-slate-500">Available Balance</dt>
              <dd className="tabular-nums mt-0.5 font-semibold text-slate-100">
                {formatCurrency(availableBalance)}
              </dd>
            </div>
            <div className="rounded-lg border border-[#252c38] bg-[#181d26] p-2.5">
              <dt className="text-[11px] text-slate-500">Used Margin</dt>
              <dd className="tabular-nums mt-0.5 font-semibold text-slate-200">
                {formatCurrency(usedMargin)}
              </dd>
            </div>
            <div className="rounded-lg border border-[#252c38] bg-[#181d26] p-2.5">
              <dt className="text-[11px] text-slate-500">Realized P&L</dt>
              <dd
                className={`tabular-nums mt-0.5 font-semibold ${
                  realizedPnl >= 0 ? 'text-[#4ade80]' : 'text-[#f87171]'
                }`}
              >
                {formatCurrency(realizedPnl, true)}
              </dd>
            </div>
            <div className="rounded-lg border border-[#252c38] bg-[#181d26] p-2.5">
              <dt className="text-[11px] text-slate-500">Unrealized P&L</dt>
              <dd
                className={`tabular-nums mt-0.5 font-semibold ${
                  unrealizedPnl >= 0 ? 'text-[#4ade80]' : 'text-[#f87171]'
                }`}
              >
                {formatCurrency(unrealizedPnl, true)}
              </dd>
            </div>
            <div className="col-span-2 rounded-lg border border-[#9fe870]/25 bg-[#9fe870]/8 p-2.5 flex items-center justify-between">
              <dt className="font-medium text-slate-300">Net Portfolio P&L</dt>
              <dd
                className={`tabular-nums text-sm font-semibold ${
                  netPortfolioPnl >= 0 ? 'text-[#4ade80]' : 'text-[#f87171]'
                }`}
              >
                {formatCurrency(netPortfolioPnl, true)}
              </dd>
            </div>
          </dl>

          <div className="flex flex-col justify-between md:col-span-5">
            <div className="h-40 w-full">
              <ResponsiveContainer width="100%" height="100%">
                <PieChart>
                  <Pie
                    data={allocation}
                    dataKey="pct"
                    nameKey="asset"
                    cx="50%"
                    cy="50%"
                    innerRadius={42}
                    outerRadius={64}
                    paddingAngle={3}
                    stroke="#13171e"
                    strokeWidth={2}
                  >
                    {allocation.map((slice) => (
                      <Cell key={slice.asset} fill={slice.color} />
                    ))}
                  </Pie>
                  <Tooltip
                    contentStyle={{
                      backgroundColor: '#13171e',
                      borderColor: '#252c38',
                      borderRadius: '8px',
                      fontSize: '12px',
                      color: '#f1f5f9',
                    }}
                    formatter={(val, name) => [`${val}%`, `${name} (Demo)`]}
                  />
                </PieChart>
              </ResponsiveContainer>
            </div>

            <ul className="space-y-1.5 border-t border-[#252c38] pt-2.5 text-xs">
              {allocation.map((item) => (
                <li key={item.asset} className="flex items-center justify-between">
                  <div className="flex items-center gap-2">
                    <span
                      className="h-2.5 w-2.5 rounded-sm"
                      style={{ backgroundColor: item.color }}
                    />
                    <span className="font-mono font-semibold text-slate-200">
                      {item.asset}
                    </span>
                  </div>
                  <span className="tabular-nums text-slate-300">
                    {formatCurrency(item.usd)} ({item.pct}%)
                  </span>
                </li>
              ))}
            </ul>
          </div>
        </div>
      </ChartCard>

      {/* Risk & Safety Guardrails */}
      <ChartCard
        title="Paper Risk & Safety Guardrails"
        subtitle="Simulated pre-trade and portfolio safety controls"
        badge="SIMULATED DEMO DATA"
        className="xl:col-span-6"
        action={
          <button
            type="button"
            onClick={onToggleStaleWarning}
            className="rounded border border-[#252c38] bg-[#181d26] px-2 py-1 text-[11px] text-slate-300 hover:text-white"
          >
            {staleMarketWarning ? 'Clear Stale Feed Sim' : 'Simulate Stale Feed'}
          </button>
        }
      >
        <div className="space-y-3 text-xs">
          {/* Stale Market Data Warning */}
          {staleMarketWarning && (
            <div className="flex items-start gap-2.5 rounded-lg border border-amber-500/35 bg-amber-500/12 px-3 py-2.5 text-amber-100">
              <WifiOff className="mt-0.5 h-4 w-4 shrink-0 text-amber-400" aria-hidden="true" />
              <div>
                <p className="font-semibold text-amber-300">
                  Stale Market Data Warning (Simulated)
                </p>
                <p className="text-[11px] text-amber-100/80">
                  Live market feed is offline. Simulated paper fills pause automatically when price age exceeds heartbeat limits.
                </p>
              </div>
            </div>
          )}

          {/* Emergency Stop Active Banner */}
          {emergencyStopped && (
            <div className="flex flex-wrap items-center justify-between gap-2 rounded-lg border border-[#ef4444]/40 bg-[#ef4444]/15 px-3 py-2.5 text-[#fca5a5]">
              <div className="flex items-center gap-2">
                <ShieldAlert className="h-4 w-4 shrink-0 text-[#ef4444]" />
                <span className="font-semibold text-[#f87171]">
                  Emergency Paper-Trading Stop Active — All paper strategies halted.
                </span>
              </div>
              <button
                type="button"
                onClick={onResetEmergencyStop}
                className="rounded border border-[#ef4444]/40 bg-[#1c1215] px-2.5 py-1 text-[11px] font-medium text-[#fca5a5] hover:bg-[#ef4444]/25"
              >
                Reset Safety Latch
              </button>
            </div>
          )}

          {/* Simulated Risk Limit Bars */}
          <div className="grid gap-2.5 sm:grid-cols-2">
            <div className="rounded-lg border border-[#252c38] bg-[#181d26] p-3">
              <div className="flex items-center justify-between">
                <span className="text-slate-400">Daily Loss Limit</span>
                <span className="tabular-nums font-mono text-slate-200">
                  0.0% / -{maxDailyLossPct.toFixed(1)}%
                </span>
              </div>
              <div className="mt-2 h-1.5 w-full overflow-hidden rounded-full bg-[#0b0d10]">
                <div className="h-full w-[8%] rounded-full bg-[#9fe870]" />
              </div>
            </div>

            <div className="rounded-lg border border-[#252c38] bg-[#181d26] p-3">
              <div className="flex items-center justify-between">
                <span className="text-slate-400">Max Drawdown Limit</span>
                <span className="tabular-nums font-mono text-slate-200">
                  -0.9% / -{maxDrawdownPct.toFixed(1)}%
                </span>
              </div>
              <div className="mt-2 h-1.5 w-full overflow-hidden rounded-full bg-[#0b0d10]">
                <div className="h-full w-[14%] rounded-full bg-[#9fe870]" />
              </div>
            </div>

            <div className="rounded-lg border border-[#252c38] bg-[#181d26] p-3">
              <div className="flex items-center justify-between">
                <span className="text-slate-400">Portfolio Exposure</span>
                <span className="tabular-nums font-mono text-slate-200">
                  {exposurePct}% / 75.0%
                </span>
              </div>
              <div className="mt-2 h-1.5 w-full overflow-hidden rounded-full bg-[#0b0d10]">
                <div
                  className="h-full rounded-full bg-sky-400"
                  style={{ width: `${Math.min(100, exposurePct)}%` }}
                />
              </div>
            </div>

            <div className="rounded-lg border border-[#252c38] bg-[#181d26] p-3 flex items-center justify-between">
              <div>
                <span className="text-slate-400">Per-Trade Risk / Max Lev.</span>
                <p className="mt-0.5 font-mono font-semibold text-slate-100">
                  {perTradeRiskPct}% • {maxLeverage}x cap
                </p>
              </div>
              <ShieldCheck className="h-4 w-4 text-[#9fe870]" aria-hidden="true" />
            </div>
          </div>

          {/* Emergency Paper-Trading Stop Control */}
          <div className="flex flex-wrap items-center justify-between gap-2 border-t border-[#252c38] pt-3">
            <span className="text-[11px] text-slate-400">
              Halts all running paper strategies immediately inside this simulation.
            </span>

            {!confirmEmergency ? (
              <button
                type="button"
                disabled={emergencyStopped}
                onClick={() => setConfirmEmergency(true)}
                className="inline-flex items-center gap-1.5 rounded-lg border border-[#ef4444]/40 bg-[#ef4444]/15 px-3 py-1.5 font-semibold text-[#fca5a5] hover:bg-[#ef4444]/25 disabled:opacity-45"
              >
                <AlertTriangle className="h-3.5 w-3.5" aria-hidden="true" />
                Emergency Paper Stop
              </button>
            ) : (
              <div className="flex items-center gap-2">
                <button
                  type="button"
                  onClick={() => {
                    setConfirmEmergency(false)
                    onEmergencyStop()
                  }}
                  className="rounded-lg bg-[#ef4444] px-3 py-1.5 font-semibold text-white hover:bg-[#dc2626]"
                >
                  Confirm Stop All
                </button>
                <button
                  type="button"
                  onClick={() => setConfirmEmergency(false)}
                  className="rounded-lg border border-[#252c38] bg-[#181d26] px-2.5 py-1.5 text-slate-300"
                >
                  Cancel
                </button>
              </div>
            )}
          </div>
        </div>
      </ChartCard>
    </section>
  )
}
