import { AlertTriangle, ShieldOff } from 'lucide-react'
import { StatusIndicator } from '../StatusIndicator'

export function LiveSafetyHeader() {
  return (
    <section
      aria-label="Live trading safety status"
      className="rounded-xl border border-[#ef4444]/45 bg-[#191115] p-4"
    >
      <div className="flex flex-col gap-3 lg:flex-row lg:items-center lg:justify-between">
        <div className="flex items-start gap-3">
          <div className="flex h-9 w-9 shrink-0 items-center justify-center rounded-lg border border-[#ef4444]/40 bg-[#ef4444]/15 text-[#ef4444]">
            <AlertTriangle className="h-5 w-5" aria-hidden="true" />
          </div>
          <div>
            <div className="flex flex-wrap items-center gap-2">
              <span className="rounded bg-[#ef4444] px-2 py-0.5 text-[11px] font-bold uppercase tracking-wider text-white">
                LIVE MODE UI PREVIEW
              </span>
              <span className="inline-flex items-center gap-1 rounded border border-[#ef4444]/35 bg-[#ef4444]/10 px-2 py-0.5 text-[11px] font-semibold text-[#fca5a5]">
                <ShieldOff className="h-3 w-3" aria-hidden="true" />
                SIMULATED DEMO DATA ONLY
              </span>
            </div>
            <p className="mt-1.5 text-xs leading-relaxed text-[#fecaca]">
              This Live Trading interface is <strong>NOT connected to Delta Exchange or any real exchange</strong>. No API keys are configured, execution is disabled, and all figures and actions below are frontend-only simulations.
            </p>
          </div>
        </div>
      </div>

      <div className="mt-3.5 flex flex-wrap gap-2 border-t border-[#ef4444]/25 pt-3">
        <StatusIndicator
          label="Exchange connection"
          value="DEMO / NOT CONNECTED"
          tone="danger"
        />
        <StatusIndicator
          label="Account status"
          value="SIMULATED"
          tone="warning"
        />
        <StatusIndicator
          label="Execution engine"
          value="DISABLED"
          tone="danger"
        />
        <StatusIndicator
          label="Risk engine"
          value="DEMO"
          tone="warning"
        />
        <StatusIndicator
          label="Trading permission"
          value="NOT AUTHORIZED"
          tone="danger"
        />
      </div>
    </section>
  )
}
