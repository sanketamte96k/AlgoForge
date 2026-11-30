import { Database, Info, Lock, ShieldOff } from 'lucide-react'
import { SUPPORTED_EXCHANGE_INSTRUMENTS } from '../../services/mockSettingsData'
import { ChartCard } from '../ChartCard'
import { StatusIndicator } from '../StatusIndicator'

interface ExchangeSecurityDataSettingsProps {
  sessionTimeoutMinutes: number
  onChangeSessionTimeout: (minutes: number) => void
}

export function ExchangeSecurityDataSettings({
  sessionTimeoutMinutes,
  onChangeSessionTimeout,
}: ExchangeSecurityDataSettingsProps) {
  return (
    <div className="space-y-6">
      {/* 2. Exchange Settings — Delta Exchange India (NOT CONNECTED, No API key inputs) */}
      <ChartCard
        title="Exchange Settings — Delta Exchange India"
        subtitle="Planned venue configuration placeholder (frontend phase only)"
        badge="NOT CONNECTED"
        action={
          <StatusIndicator
            label="Delta Exchange India"
            value="NOT CONNECTED"
            tone="danger"
          />
        }
      >
        <div className="space-y-4 text-xs">
          <div className="flex items-start gap-2.5 rounded-xl border border-[#ef4444]/35 bg-[#ef4444]/10 p-3.5 text-[#fca5a5]">
            <ShieldOff className="mt-0.5 h-4 w-4 shrink-0 text-[#ef4444]" />
            <div>
              <p className="font-semibold text-[#f87171]">
                API Key Storage & Exchange Integration Disabled
              </p>
              <p className="mt-0.5 text-[11px] leading-relaxed">
                This frontend-only phase does NOT request, accept, or store real API keys or secrets. Secure encrypted exchange integration for Delta Exchange India will be implemented in a later backend phase.
              </p>
            </div>
          </div>

          <div className="grid gap-4 md:grid-cols-2">
            <div className="rounded-xl border border-[#252c38] bg-[#181d26] p-4 space-y-2">
              <h3 className="font-semibold uppercase tracking-wider text-slate-300">
                Connection Placeholder
              </h3>
              <div className="flex justify-between">
                <span className="text-slate-400">Target Venue</span>
                <span className="font-semibold text-slate-100">
                  Delta Exchange India (Planned)
                </span>
              </div>
              <div className="flex justify-between">
                <span className="text-slate-400">Connection Status</span>
                <span className="font-mono font-semibold text-[#f87171]">
                  NOT CONNECTED
                </span>
              </div>
              <div className="flex justify-between">
                <span className="text-slate-400">Order Execution</span>
                <span className="font-mono font-semibold text-[#f87171]">
                  DISABLED
                </span>
              </div>
              <div className="flex justify-between">
                <span className="text-slate-400">Credential Handling</span>
                <span className="text-slate-300">Backend Vault Required</span>
              </div>
            </div>

            <div className="rounded-xl border border-[#252c38] bg-[#181d26] p-4">
              <h3 className="font-semibold uppercase tracking-wider text-slate-300">
                Supported Instruments (Planned)
              </h3>
              <ul className="mt-2.5 space-y-2">
                {SUPPORTED_EXCHANGE_INSTRUMENTS.map((inst) => (
                  <li
                    key={inst.pair}
                    className="flex items-center justify-between rounded-lg border border-[#252c38] bg-[#13171e] px-3 py-2"
                  >
                    <div>
                      <span className="font-mono font-semibold text-slate-100">
                        {inst.pair}
                      </span>
                      <span className="ml-2 text-slate-400">{inst.asset}</span>
                    </div>
                    <span className="rounded border border-[#252c38] bg-[#181d26] px-2 py-0.5 text-[10px] text-slate-400">
                      {inst.status}
                    </span>
                  </li>
                ))}
              </ul>
            </div>
          </div>
        </div>
      </ChartCard>

      {/* 4. Security Settings */}
      <ChartCard
        title="Security Settings"
        subtitle="Backend-dependent security controls are explicitly marked NOT IMPLEMENTED"
        badge="NOT IMPLEMENTED"
      >
        <div className="space-y-4 text-xs">
          <div className="flex items-center gap-2 rounded-lg border border-amber-500/30 bg-amber-500/10 px-3 py-2 text-amber-200">
            <Lock className="h-3.5 w-3.5 shrink-0 text-amber-400" />
            <span>
              Authentication and server-side security controls are NOT IMPLEMENTED in this frontend prototype. No passwords or credentials are persisted.
            </span>
          </div>

          <div className="grid gap-3 sm:grid-cols-2 lg:grid-cols-3">
            {[
              {
                title: 'Password Management',
                status: 'NOT IMPLEMENTED',
                detail: 'Requires backend identity service & salted hashing.',
              },
              {
                title: 'Two-Factor Authentication (2FA)',
                status: 'NOT IMPLEMENTED',
                detail: 'TOTP / hardware key verification requires backend auth.',
              },
              {
                title: 'Active Sessions',
                status: 'NOT IMPLEMENTED',
                detail: 'Single local browser tab active; no server session store.',
              },
              {
                title: 'Login History',
                status: 'NOT IMPLEMENTED',
                detail: 'Authentication audit log requires backend identity events.',
              },
              {
                title: 'Recovery Codes',
                status: 'NOT IMPLEMENTED',
                detail: 'One-time recovery code generation requires backend vault.',
              },
            ].map((item) => (
              <div
                key={item.title}
                className="flex flex-col justify-between rounded-xl border border-[#252c38] bg-[#181d26] p-3.5"
              >
                <div>
                  <div className="flex items-center justify-between gap-2">
                    <h3 className="font-semibold text-slate-100">{item.title}</h3>
                    <span className="rounded border border-amber-500/30 bg-amber-500/10 px-1.5 py-0.5 text-[10px] font-semibold text-amber-300">
                      {item.status}
                    </span>
                  </div>
                  <p className="mt-1.5 text-[11px] text-slate-400">
                    {item.detail}
                  </p>
                </div>
              </div>
            ))}

            <div className="rounded-xl border border-[#252c38] bg-[#181d26] p-3.5 space-y-2">
              <div className="flex items-center justify-between gap-2">
                <h3 className="font-semibold text-slate-100">
                  Session Timeout (UI Pref)
                </h3>
                <span className="rounded border border-amber-500/30 bg-amber-500/10 px-1.5 py-0.5 text-[10px] font-semibold text-amber-300">
                  NOT ENFORCED
                </span>
              </div>
              <select
                aria-label="Session timeout preference"
                value={sessionTimeoutMinutes}
                onChange={(e) => onChangeSessionTimeout(Number(e.target.value))}
                className="w-full rounded-lg border border-[#252c38] bg-[#0b0d10] px-2.5 py-1.5 font-mono text-slate-100 outline-none focus:border-[#9fe870]"
              >
                <option value={15}>15 minutes (UI Preference)</option>
                <option value={30}>30 minutes (UI Preference)</option>
                <option value={60}>60 minutes (UI Preference)</option>
              </select>
              <p className="text-[11px] text-slate-500">
                Backend token expiry is NOT IMPLEMENTED yet.
              </p>
            </div>
          </div>
        </div>
      </ChartCard>

      {/* 5. Data & Backup Settings + 6. Application Information */}
      <div className="grid gap-4 xl:grid-cols-12">
        <ChartCard
          title="Data & Backup Settings"
          subtitle="Planned persistence and archival capabilities"
          badge="NOT CONNECTED"
          className="xl:col-span-7"
        >
          <div className="grid gap-3 sm:grid-cols-2 text-xs">
            {[
              {
                label: 'Database Backups',
                status: 'NOT CONNECTED',
                note: 'Automated PostgreSQL snapshots planned for backend phase.',
              },
              {
                label: 'Historical Market Data',
                status: 'NOT CONNECTED',
                note: 'Currently using synthetic DEMO DATA; no real candles downloaded.',
              },
              {
                label: 'Audit Retention Policy',
                status: 'NOT IMPLEMENTED',
                note: 'Immutable long-term audit storage awaits backend database.',
              },
              {
                label: 'Data Export (CSV / JSON)',
                status: 'NOT IMPLEMENTED',
                note: 'Server-side signed exports planned in later phase.',
              },
              {
                label: 'Backup Status',
                status: 'NOT CONNECTED',
                note: 'No active backup schedule in browser-only prototype.',
              },
            ].map((item) => (
              <div
                key={item.label}
                className="rounded-lg border border-[#252c38] bg-[#181d26] p-3"
              >
                <div className="flex items-center justify-between gap-2">
                  <span className="flex items-center gap-1.5 font-semibold text-slate-100">
                    <Database className="h-3.5 w-3.5 text-slate-400" />
                    {item.label}
                  </span>
                  <span className="rounded border border-[#ef4444]/30 bg-[#ef4444]/10 px-1.5 py-0.5 text-[10px] font-semibold text-[#f87171]">
                    {item.status}
                  </span>
                </div>
                <p className="mt-1.5 text-[11px] text-slate-400">{item.note}</p>
              </div>
            ))}
          </div>
        </ChartCard>

        <ChartCard
          title="Application Information"
          subtitle="AlgoForge frontend build metadata"
          badge="FRONTEND PROTOTYPE"
          className="xl:col-span-5"
        >
          <dl className="space-y-2.5 text-xs">
            {[
              { label: 'Application', value: 'AlgoForge' },
              { label: 'Frontend Version', value: 'v0.1.0-phase1' },
              { label: 'Environment', value: 'Development / Demo' },
              { label: 'Exchange', value: 'Delta Exchange India (Planned)' },
              { label: 'Execution', value: 'Disabled' },
              { label: 'Application Status', value: 'Frontend Prototype' },
            ].map((row) => (
              <div
                key={row.label}
                className="flex items-center justify-between rounded-lg border border-[#252c38] bg-[#181d26] px-3.5 py-2.5"
              >
                <dt className="text-slate-400">{row.label}</dt>
                <dd className="font-mono font-semibold text-slate-100">
                  {row.value}
                </dd>
              </div>
            ))}
          </dl>

          <div className="mt-3 flex items-center gap-2 text-[11px] text-slate-500">
            <Info className="h-3.5 w-3.5 text-[#9fe870]" />
            <span>Isolated workspace — Indian-market SignalForge untouched.</span>
          </div>
        </ChartCard>
      </div>
    </div>
  )
}
