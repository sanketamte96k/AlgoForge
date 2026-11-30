import { AlertTriangle, Database } from 'lucide-react'
import { useMemo, useState } from 'react'
import { DEMO_HISTORICAL_DATA_INVENTORY } from '../../services/mockResearchData'
import type { ResearchInstrument } from '../../types/research'
import { ChartCard } from '../ChartCard'

export function HistoricalDataPanel() {
  const [instrumentFilter, setInstrumentFilter] = useState<'ALL' | ResearchInstrument>('ALL')

  const rows = useMemo(() => {
    if (instrumentFilter === 'ALL') return DEMO_HISTORICAL_DATA_INVENTORY
    return DEMO_HISTORICAL_DATA_INVENTORY.filter(
      (row) => row.instrument === instrumentFilter,
    )
  }, [instrumentFilter])

  return (
    <div className="space-y-4">
      <div className="flex flex-wrap items-center justify-between gap-3 rounded-xl border border-amber-500/30 bg-amber-500/10 px-4 py-3 text-xs text-amber-200">
        <div className="flex items-center gap-2.5">
          <AlertTriangle className="h-4 w-4 shrink-0 text-amber-400" aria-hidden="true" />
          <span>
            <strong className="font-semibold">Simulated DEMO DATA Inventory:</strong>{' '}
            All coverage windows, record counts, and quality metrics are illustrative placeholders. No historical market data has been downloaded from any exchange.
          </span>
        </div>
      </div>

      <ChartCard
        title="Historical Data Management Inventory"
        subtitle="Simulated dataset readiness for research and backtesting"
        badge="DEMO DATA"
        action={
          <div className="flex items-center gap-1.5 text-xs">
            {(['ALL', 'BTC', 'ETH', 'PAXG'] as const).map((asset) => (
              <button
                key={asset}
                type="button"
                onClick={() => setInstrumentFilter(asset)}
                className={`rounded-md border px-2.5 py-1 font-mono transition-colors ${
                  instrumentFilter === asset
                    ? 'border-[#9fe870]/45 bg-[#9fe870]/12 text-[#9fe870]'
                    : 'border-[#252c38] bg-[#181d26] text-slate-400 hover:text-slate-200'
                }`}
              >
                {asset}
              </button>
            ))}
          </div>
        }
      >
        <div className="overflow-x-auto">
          <table className="w-full min-w-[780px] text-left text-xs">
            <thead>
              <tr className="border-b border-[#252c38] text-[11px] font-semibold uppercase tracking-wider text-slate-500">
                <th className="pb-2.5 pr-3">Instrument</th>
                <th className="px-3 pb-2.5">Timeframe</th>
                <th className="px-3 pb-2.5">Historical Coverage</th>
                <th className="px-3 pb-2.5">Data Source</th>
                <th className="px-3 pb-2.5 text-right">Record Count</th>
                <th className="px-3 pb-2.5 text-right">Missing Data %</th>
                <th className="pl-3 pb-2.5 text-right">Quality Status</th>
              </tr>
            </thead>
            <tbody className="divide-y divide-[#202733]">
              {rows.map((row) => (
                <tr key={row.id} className="hover:bg-[#181d26]/60">
                  <td className="py-3 pr-3">
                    <div className="flex items-center gap-2">
                      <Database className="h-3.5 w-3.5 text-[#9fe870]" aria-hidden="true" />
                      <span className="font-mono font-semibold text-slate-100">
                        {row.pair}
                      </span>
                    </div>
                  </td>
                  <td className="px-3 font-mono text-slate-300">{row.timeframe}</td>
                  <td className="px-3 text-slate-300">{row.coverage}</td>
                  <td className="px-3 text-slate-400">{row.source}</td>
                  <td className="tabular-nums px-3 text-right font-mono text-slate-200">
                    {row.recordCount.toLocaleString('en-US')}
                  </td>
                  <td className="tabular-nums px-3 text-right font-mono text-slate-300">
                    {row.missingPct.toFixed(2)}%
                  </td>
                  <td className="py-3 pl-3 text-right">
                    <span
                      className={`inline-flex rounded border px-2 py-0.5 text-[11px] font-medium ${
                        row.qualityStatus === 'Verified (Demo)'
                          ? 'border-[#22c55e]/30 bg-[#22c55e]/10 text-[#4ade80]'
                          : 'border-amber-500/30 bg-amber-500/10 text-amber-300'
                      }`}
                    >
                      {row.qualityStatus}
                    </span>
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      </ChartCard>
    </div>
  )
}
