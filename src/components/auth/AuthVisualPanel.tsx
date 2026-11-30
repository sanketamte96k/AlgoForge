import { Cpu, Layers, Lock, ShieldCheck } from 'lucide-react'

const SUPPORTED_INSTRUMENTS = [
  {
    symbol: 'BTC',
    name: 'Bitcoin Perpetual',
    color: '#9fe870',
  },
  {
    symbol: 'ETH',
    name: 'Ethereum Perpetual',
    color: '#60a5fa',
  },
  {
    symbol: 'PAXG',
    name: 'PAX Gold Perpetual',
    color: '#eab308',
  },
] as const

export function AuthVisualPanel() {
  return (
    <aside
      aria-label="AlgoForge platform overview"
      className="relative flex flex-col justify-between overflow-hidden rounded-2xl border border-[#252c38] bg-[#11151b] p-5 sm:p-7 lg:h-full lg:p-9"
    >
      {/* Subtle Architectural Grid Backdrop */}
      <div
        aria-hidden="true"
        className="pointer-events-none absolute inset-0 opacity-[0.04]"
        style={{
          backgroundImage:
            'linear-gradient(to right, #94a3b8 1px, transparent 1px), linear-gradient(to bottom, #94a3b8 1px, transparent 1px)',
          backgroundSize: '36px 36px',
        }}
      />

      {/* Top Brand Header */}
      <div className="relative z-10 space-y-4">
        <div className="inline-flex items-center gap-2 rounded-md border border-[#9fe870]/30 bg-[#9fe870]/10 px-2.5 py-1 text-[10px] font-semibold uppercase tracking-[0.14em] text-[#9fe870]">
          <span>AUTONOMOUS QUANTITATIVE TRADING PLATFORM</span>
        </div>

        <div>
          <h2 className="text-2xl font-semibold tracking-tight text-slate-100 sm:text-3xl">
            ALGO<span className="text-[#9fe870]">FORGE</span>
          </h2>
          <p className="mt-1.5 text-sm font-medium tracking-wide text-slate-300 sm:text-base">
            Build. Validate. Automate.
          </p>
          <p className="mt-1 text-xs text-slate-400">
            Engineered Intelligence. Automated Execution.
          </p>
        </div>
      </div>

      {/* Abstract Quantitative Finance Visual (No Candlestick / OHLC / Live Prices) */}
      <div className="relative z-10 my-5 hidden rounded-xl border border-[#252c38] bg-[#0d1015] p-4 sm:block lg:my-6">
        <div className="mb-3 flex items-center justify-between text-[11px] text-slate-400">
          <span className="font-mono uppercase tracking-wider text-slate-300">
            Systematic Pipeline Architecture
          </span>
          <span className="rounded border border-[#252c38] bg-[#161b23] px-1.5 py-0.5 font-mono text-[10px] text-slate-400">
            ABSTRACT MODEL
          </span>
        </div>

        <svg
          viewBox="0 0 560 210"
          role="img"
          aria-label="Abstract quantitative equity trajectory and execution pipeline diagram"
          className="h-44 w-full lg:h-52"
        >
          <defs>
            <linearGradient id="authAreaFill" x1="0" y1="0" x2="0" y2="1">
              <stop offset="0%" stopColor="#9fe870" stopOpacity="0.22" />
              <stop offset="100%" stopColor="#9fe870" stopOpacity="0.0" />
            </linearGradient>
          </defs>

          {/* Horizontal reference grid */}
          <line x1="20" y1="40" x2="540" y2="40" stroke="#1e2530" strokeDasharray="4 4" />
          <line x1="20" y1="88" x2="540" y2="88" stroke="#1e2530" strokeDasharray="4 4" />
          <line x1="20" y1="136" x2="540" y2="136" stroke="#252c38" />
          <line x1="20" y1="176" x2="540" y2="176" stroke="#1e2530" strokeDasharray="4 4" />

          {/* Secondary regime envelope line */}
          <path
            d="M 24 148 C 92 142, 134 118, 198 124 C 262 130, 304 94, 372 98 C 436 102, 480 68, 536 62"
            fill="none"
            stroke="#60a5fa"
            strokeWidth="1.6"
            strokeOpacity="0.65"
            strokeDasharray="5 4"
          />

          {/* Primary abstract quantitative curve + soft fill */}
          <path
            d="M 24 162 C 88 156, 126 122, 186 112 C 242 103, 276 120, 336 86 C 392 54, 456 60, 536 28 L 536 176 L 24 176 Z"
            fill="url(#authAreaFill)"
          />
          <path
            d="M 24 162 C 88 156, 126 122, 186 112 C 242 103, 276 120, 336 86 C 392 54, 456 60, 536 28"
            fill="none"
            stroke="#9fe870"
            strokeWidth="2.4"
          />

          {/* Pipeline checkpoints */}
          {[
            { x: 24, y: 162, label: 'SIGNAL' },
            { x: 186, y: 112, label: 'VALIDATE' },
            { x: 336, y: 86, label: 'RISK GATE' },
            { x: 536, y: 28, label: 'CONTROL' },
          ].map((node) => (
            <g key={node.label}>
              <circle
                cx={node.x}
                cy={node.y}
                r="4.5"
                fill="#0b0d10"
                stroke="#9fe870"
                strokeWidth="2"
              />
              <text
                x={node.x === 536 ? node.x - 4 : node.x}
                y={node.y + 18}
                textAnchor={node.x === 536 ? 'end' : node.x === 24 ? 'start' : 'middle'}
                fill="#94a3b8"
                fontSize="9"
                fontFamily="JetBrains Mono, monospace"
              >
                {node.label}
              </text>
            </g>
          ))}
        </svg>

        <div className="mt-2 grid grid-cols-3 gap-2 border-t border-[#202733] pt-3 text-[11px]">
          <div className="flex items-center gap-1.5 text-slate-300">
            <Cpu className="h-3.5 w-3.5 text-[#9fe870]" aria-hidden="true" />
            <span>Backtest & Validation</span>
          </div>
          <div className="flex items-center gap-1.5 text-slate-300">
            <ShieldCheck className="h-3.5 w-3.5 text-[#9fe870]" aria-hidden="true" />
            <span>Pre-Trade Risk Caps</span>
          </div>
          <div className="flex items-center gap-1.5 text-slate-300">
            <Layers className="h-3.5 w-3.5 text-[#9fe870]" aria-hidden="true" />
            <span>Audit & Reconciliation</span>
          </div>
        </div>
      </div>

      {/* Bottom Supported Instruments + Sandbox Boundary Note */}
      <div className="relative z-10 mt-4 space-y-3 sm:mt-0">
        <div>
          <div className="mb-2 text-[10px] font-semibold uppercase tracking-wider text-slate-500">
            Supported Instruments
          </div>
          <div className="grid grid-cols-3 gap-2.5">
            {SUPPORTED_INSTRUMENTS.map((asset) => (
              <div
                key={asset.symbol}
                className="rounded-xl border border-[#252c38] bg-[#161b23] px-3 py-2.5 transition-colors hover:border-[#323c4c]"
              >
                <div className="flex items-center gap-2">
                  <span
                    className="h-2 w-2 rounded-xs"
                    style={{ backgroundColor: asset.color }}
                    aria-hidden="true"
                  />
                  <span className="font-mono text-xs font-semibold text-slate-100">
                    {asset.symbol}
                  </span>
                </div>
                <p className="mt-1 truncate text-[10px] text-slate-400">
                  {asset.name}
                </p>
              </div>
            ))}
          </div>
        </div>

        <div className="flex items-center justify-between gap-2 rounded-lg border border-[#252c38] bg-[#0d1015] px-3 py-2 text-[11px] text-slate-400">
          <span className="inline-flex items-center gap-1.5">
            <Lock className="h-3.5 w-3.5 text-slate-400" aria-hidden="true" />
            <span>Frontend UI Prototype</span>
          </span>
          <span className="font-mono text-[10px] uppercase text-slate-500">
            Exchange: Disconnected
          </span>
        </div>
      </div>
    </aside>
  )
}
