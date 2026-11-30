import { Search } from 'lucide-react'
import { useMemo, useState } from 'react'
import type { ClosedPositionRecord } from '../../types/positions'
import { formatCurrency } from '../../utils/formatters'
import { ChartCard } from '../ChartCard'

interface ClosedPositionsHistoryProps {
  records: ClosedPositionRecord[]
}

export function ClosedPositionsHistory({ records }: ClosedPositionsHistoryProps) {
  const [search, setSearch] = useState('')

  const filtered = useMemo(() => {
    const q = search.trim().toLowerCase()
    if (!q) return records
    return records.filter(
      (r) =>
        r.strategyName.toLowerCase().includes(q) ||
        r.pair.toLowerCase().includes(q) ||
        r.exitReason.toLowerCase().includes(q) ||
        r.id.toLowerCase().includes(q),
    )
  }, [records, search])

  return (
    <ChartCard
      title={`Closed Positions History (${records.length})`}
      subtitle="Searchable historical simulated position closures"
      badge="SIMULATED DEMO DATA"
      action={
        <div className="relative">
          <Search
            className="pointer-events-none absolute left-2.5 top-1/2 h-3.5 w-3.5 -translate-y-1/2 text-slate-500"
            aria-hidden="true"
          />
          <input
            type="search"
            value={search}
            onChange={(e) => setSearch(e.target.value)}
            placeholder="Search closed positions..."
            aria-label="Search closed positions history"
            className="rounded-lg border border-[#252c38] bg-[#0b0d10] py-1.5 pl-8 pr-2.5 text-xs text-slate-100 placeholder:text-slate-500 outline-none focus:border-[#9fe870]"
          />
        </div>
      }
    >
      <div className="overflow-x-auto">
        <table className="w-full min-w-[920px] text-left text-xs">
          <thead>
            <tr className="border-b border-[#252c38] text-[11px] font-semibold uppercase tracking-wider text-slate-500">
              <th className="pb-2.5 pr-3">Strategy & Version</th>
              <th className="px-3 pb-2.5">Instrument / Dir.</th>
              <th className="px-3 pb-2.5 text-right">Entry → Exit</th>
              <th className="px-3 pb-2.5">Holding Duration</th>
              <th className="px-3 pb-2.5 text-right">Gross P&L</th>
              <th className="px-3 pb-2.5 text-right">Total Costs</th>
              <th className="px-3 pb-2.5 text-right">Final Net P&L</th>
              <th className="pl-3 pb-2.5">Exit Reason</th>
            </tr>
          </thead>
          <tbody className="divide-y divide-[#202733]">
            {filtered.length === 0 ? (
              <tr>
                <td colSpan={8} className="py-8 text-center text-slate-500">
                  No closed simulated positions match your search.
                </td>
              </tr>
            ) : (
              filtered.map((rec) => (
                <tr key={rec.id} className="hover:bg-[#181d26]/60">
                  <td className="py-3 pr-3">
                    <div className="font-semibold text-slate-100">
                      {rec.strategyName}
                    </div>
                    <div className="font-mono text-[11px] text-slate-500">
                      {rec.strategyVersion} • {rec.tradingMode}
                    </div>
                  </td>
                  <td className="px-3">
                    <div className="font-mono text-slate-200">
                      {rec.pair} ({rec.direction})
                    </div>
                    <div className="text-[11px] text-slate-500">
                      {rec.quantityLabel}
                    </div>
                  </td>
                  <td className="tabular-nums px-3 text-right font-mono text-slate-300">
                    {formatCurrency(rec.entryPrice)} → {formatCurrency(rec.exitPrice)}
                  </td>
                  <td className="px-3 font-mono text-slate-300">
                    {rec.holdingDuration}
                  </td>
                  <td
                    className={`tabular-nums px-3 text-right font-medium ${
                      rec.grossPnl >= 0 ? 'text-[#4ade80]' : 'text-[#f87171]'
                    }`}
                  >
                    {formatCurrency(rec.grossPnl, true)}
                  </td>
                  <td className="tabular-nums px-3 text-right text-[#f87171]">
                    -{formatCurrency(rec.totalCosts)}
                  </td>
                  <td
                    className={`tabular-nums px-3 text-right font-semibold ${
                      rec.finalNetPnl >= 0 ? 'text-[#4ade80]' : 'text-[#f87171]'
                    }`}
                  >
                    {formatCurrency(rec.finalNetPnl, true)}
                  </td>
                  <td className="py-3 pl-3 text-slate-300">{rec.exitReason}</td>
                </tr>
              ))
            )}
          </tbody>
        </table>
      </div>
    </ChartCard>
  )
}
