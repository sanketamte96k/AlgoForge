import {
  Activity,
  AlertTriangle,
  DollarSign,
  Info,
  Layers,
  ShieldAlert,
  TrendingDown,
  Wallet,
} from 'lucide-react'
import { lazy, Suspense, useMemo, useState } from 'react'
import { LoadingFallback } from '../components/LoadingFallback'
import { MetricCard } from '../components/MetricCard'
import { PageHeader } from '../components/PageHeader'
import { StatusIndicator } from '../components/StatusIndicator'
import { RiskConfigPanel } from '../components/risk/RiskConfigPanel'

const LossAndDrawdownMonitor = lazy(() =>
  import('../components/risk/LossAndDrawdownMonitor').then((m) => ({
    default: m.LossAndDrawdownMonitor,
  })),
)
const MarginAndLeverageMonitor = lazy(() =>
  import('../components/risk/MarginAndLeverageMonitor').then((m) => ({
    default: m.MarginAndLeverageMonitor,
  })),
)
const PortfolioExposureMonitor = lazy(() =>
  import('../components/risk/PortfolioExposureMonitor').then((m) => ({
    default: m.PortfolioExposureMonitor,
  })),
)
const RiskRulesEnginePreview = lazy(() =>
  import('../components/risk/RiskRulesEnginePreview').then((m) => ({
    default: m.RiskRulesEnginePreview,
  })),
)
import {
  DEMO_POSITION_MARGINS,
  DEMO_RISK_DAILY_HISTORY,
  DEMO_STRATEGY_EXPOSURES,
  INITIAL_RISK_CONFIG_HISTORY,
  INITIAL_RISK_RULE_EVENTS,
  PROPOSED_DEMO_RISK_DEFAULTS,
} from '../services/mockRiskCenterData'
import type {
  RiskConfigHistoryEntry,
  RiskPolicyConfig,
  RiskRuleId,
  SimulatedRuleEvent,
} from '../types/riskCenter'
import { formatCurrency } from '../utils/formatters'

type RiskTab = 'config' | 'exposure' | 'loss_dd' | 'margin' | 'rules'

function nowStamp(): string {
  return new Date().toISOString().replace('T', ' ').slice(0, 16)
}

export function RiskCenterPage() {
  const [policy, setPolicy] = useState<RiskPolicyConfig>(
    PROPOSED_DEMO_RISK_DEFAULTS,
  )
  const [configHistory, setConfigHistory] = useState<RiskConfigHistoryEntry[]>(
    INITIAL_RISK_CONFIG_HISTORY,
  )
  const [activeTab, setActiveTab] = useState<RiskTab>('config')

  const [activeRuleTriggers, setActiveRuleTriggers] = useState<
    Record<RiskRuleId, boolean>
  >({
    daily_loss: false,
    emergency_loss: false,
    exposure_limit: false,
    leverage_limit: true,
    market_data_safety: true,
  })
  const [newEntriesBlocked, setNewEntriesBlocked] = useState(true)
  const [tradingLocked, setTradingLocked] = useState(false)
  const [ruleEvents, setRuleEvents] = useState<SimulatedRuleEvent[]>(
    INITIAL_RISK_RULE_EVENTS,
  )

  const summary = useMemo(() => {
    const latest = DEMO_RISK_DAILY_HISTORY[DEMO_RISK_DAILY_HISTORY.length - 1]
    const portfolioEquity = latest.portfolioEquity
    const dailyNetPnl = latest.dailyNetPnl
    const currentDailyLossPct = Math.abs(Math.min(0, latest.dailyNetPnlPct))
    const dailyLossUtilPct = Number(
      (
        (currentDailyLossPct / Math.max(0.1, policy.dailyLossLimitPct)) *
        100
      ).toFixed(1),
    )
    const currentDrawdownPct = latest.drawdownPct
    const usedMargin = DEMO_POSITION_MARGINS.reduce(
      (s, r) => s + r.usedMarginUsd,
      0,
    )
    const marginUtilPct = Number(
      ((usedMargin / Math.max(1, portfolioEquity)) * 100).toFixed(1),
    )
    const totalExposure = DEMO_STRATEGY_EXPOSURES.reduce(
      (s, r) => s + r.grossExposureUsd,
      0,
    )
    const activeAlertsCount = Object.values(activeRuleTriggers).filter(Boolean).length

    return {
      portfolioEquity,
      dailyNetPnl,
      dailyLossUtilPct,
      currentDrawdownPct,
      marginUtilPct,
      totalExposure,
      activeAlertsCount,
    }
  }, [policy.dailyLossLimitPct, activeRuleTriggers])

  const handleApplyConfig = (next: RiskPolicyConfig) => {
    const entry: RiskConfigHistoryEntry = {
      id: `rchg-${Date.now()}`,
      timestamp: nowStamp(),
      actor: 'Demo Operator',
      previousProfile: policy.profile,
      newProfile: next.profile,
      summary: `Updated policy (${next.riskPerTradePct}% risk/trade, ${next.dailyLossLimitPct}% daily loss, ${next.emergencyLossThresholdPct}% emergency, ${next.maxDrawdownPct}% max DD, ${next.maxMarginUtilizationPct}% margin, ${next.maxSingleInstrumentPct}% single, ${next.combinedBtcEthPct}% BTC+ETH, ${next.maxLeverage}x lev).`,
    }
    setPolicy(next)
    setConfigHistory((prev) => [entry, ...prev])
  }

  const handleSimulateRule = (ruleId: RiskRuleId) => {
    setActiveRuleTriggers((prev) => ({ ...prev, [ruleId]: true }))
    const stamp = nowStamp()

    if (ruleId === 'daily_loss') {
      setNewEntriesBlocked(true)
      setRuleEvents((prev) => [
        {
          id: `rrev-${Date.now()}`,
          timestamp: stamp,
          ruleId,
          ruleName: 'Daily Loss Limit',
          severity: 'warning',
          actionsExecuted: [
            `Simulated daily loss reached -${policy.dailyLossLimitPct}% limit.`,
            'Blocked new strategy entries.',
            'Cancelled eligible simulated pending entry orders.',
            'Existing open positions preserved (NOT auto-closed).',
          ],
        },
        ...prev,
      ])
    } else if (ruleId === 'emergency_loss') {
      setNewEntriesBlocked(true)
      setTradingLocked(true)
      setRuleEvents((prev) => [
        {
          id: `rrev-${Date.now()}`,
          timestamp: stamp,
          ruleId,
          ruleName: 'Emergency Loss Threshold',
          severity: 'danger',
          actionsExecuted: [
            `Simulated emergency threshold -${policy.emergencyLossThresholdPct}% breached.`,
            'Blocked new entries & cancelled eligible pending entry orders.',
            'Simulated emergency closure attempts & verified remaining exposure.',
            'Locked trading pending manual administrator intervention.',
          ],
        },
        ...prev,
      ])
    } else if (ruleId === 'exposure_limit') {
      setNewEntriesBlocked(true)
      setRuleEvents((prev) => [
        {
          id: `rrev-${Date.now()}`,
          timestamp: stamp,
          ruleId,
          ruleName: 'Exposure Limits',
          severity: 'warning',
          actionsExecuted: [
            `Simulated BTC exposure exceeded ${policy.maxSingleInstrumentPct}% single-instrument or ${policy.combinedBtcEthPct}% BTC+ETH cap.`,
            'Prevented new entries exceeding configured exposure limits.',
          ],
        },
        ...prev,
      ])
    } else if (ruleId === 'leverage_limit') {
      setRuleEvents((prev) => [
        {
          id: `rrev-${Date.now()}`,
          timestamp: stamp,
          ruleId,
          ruleName: 'Leverage Limits',
          severity: 'warning',
          actionsExecuted: [
            `Detected simulated position leverage above ${policy.maxLeverage.toFixed(1)}x cap.`,
            'Blocked new entries exceeding configured leverage limit.',
          ],
        },
        ...prev,
      ])
    } else {
      setNewEntriesBlocked(true)
      setRuleEvents((prev) => [
        {
          id: `rrev-${Date.now()}`,
          timestamp: stamp,
          ruleId,
          ruleName: 'Market Data Safety',
          severity: 'warning',
          actionsExecuted: [
            'Market data feed offline/stale detected in frontend simulation.',
            'Blocked new strategy entries and alerted operator.',
          ],
        },
        ...prev,
      ])
    }
  }

  const handleManualUnlock = () => {
    setTradingLocked(false)
    setRuleEvents((prev) => [
      {
        id: `rrev-${Date.now()}`,
        timestamp: nowStamp(),
        ruleId: 'emergency_loss',
        ruleName: 'Manual Risk Unlock (Demo)',
        severity: 'info',
        actionsExecuted: [
          'Administrator manually unlocked simulated trading lock.',
          'New entries remain subject to active market data and exposure checks.',
        ],
      },
      ...prev,
    ])
  }

  const handleResetSimulations = () => {
    setActiveRuleTriggers({
      daily_loss: false,
      emergency_loss: false,
      exposure_limit: false,
      leverage_limit: false,
      market_data_safety: false,
    })
    setNewEntriesBlocked(false)
    setTradingLocked(false)
  }

  return (
    <div className="space-y-4 sm:space-y-5">
      <PageHeader
        title="Risk Center"
        description="Centralized risk policies, portfolio exposure concentration, daily loss & drawdown limits, margin tracking, and rule engine previews."
        badge="SIMULATED DEMO DATA"
        actions={
          <StatusIndicator
            label="Risk Engine"
            value={tradingLocked ? 'LOCKED (Sim)' : 'Demo Guard Active'}
            tone={tradingLocked ? 'danger' : 'warning'}
          />
        }
      />

      <div className="flex items-center gap-2 rounded-lg border border-[#252c38] bg-[#13171e] px-3.5 py-2.5 text-xs text-slate-400">
        <Info className="h-4 w-4 shrink-0 text-[#9fe870]" aria-hidden="true" />
        <span>
          <strong className="text-slate-200">SIMULATED DEMO DATA:</strong>{' '}
          Proposed defaults and risk engine evaluations are illustrative frontend simulations, not approved live trading settings or connected exchange guardrails.
        </span>
      </div>

      {/* 1. Risk Dashboard (8 KPI Cards) */}
      <section
        aria-label="Risk Center KPI summary"
        className="grid gap-3.5 sm:grid-cols-2 lg:grid-cols-4"
      >
        <MetricCard
          label="Portfolio Equity"
          value={formatCurrency(summary.portfolioEquity)}
          delta={policy.profile}
          deltaTone="neutral"
          sublabel="SIMULATED DEMO DATA • Reference capital"
          icon={<Wallet className="h-4 w-4" aria-hidden="true" />}
        />
        <MetricCard
          label="Daily Net P&L"
          value={formatCurrency(summary.dailyNetPnl, true)}
          delta="-0.31%"
          deltaTone={summary.dailyNetPnl >= 0 ? 'profit' : 'loss'}
          sublabel="SIMULATED DEMO DATA • Today net"
          icon={<DollarSign className="h-4 w-4" aria-hidden="true" />}
        />
        <MetricCard
          label="Daily Loss Limit Util."
          value={`${summary.dailyLossUtilPct}%`}
          delta={`Cap -${policy.dailyLossLimitPct}%`}
          deltaTone={summary.dailyLossUtilPct > 75 ? 'loss' : 'neutral'}
          sublabel="SIMULATED DEMO DATA • Daily budget"
          icon={<Activity className="h-4 w-4" aria-hidden="true" />}
        />
        <MetricCard
          label="Current Drawdown"
          value={`${summary.currentDrawdownPct.toFixed(2)}%`}
          delta="Rolling"
          deltaTone="loss"
          sublabel="SIMULATED DEMO DATA • Peak-to-current"
          icon={<TrendingDown className="h-4 w-4" aria-hidden="true" />}
        />
        <MetricCard
          label="Maximum Drawdown Limit"
          value={`-${policy.maxDrawdownPct.toFixed(1)}%`}
          delta={`Emerg -${policy.emergencyLossThresholdPct}%`}
          deltaTone="neutral"
          sublabel="SIMULATED DEMO DATA • Policy ceiling"
          icon={<ShieldAlert className="h-4 w-4" aria-hidden="true" />}
        />
        <MetricCard
          label="Margin Utilization"
          value={`${summary.marginUtilPct}%`}
          delta={`Cap ${policy.maxMarginUtilizationPct}%`}
          deltaTone={
            summary.marginUtilPct > policy.maxMarginUtilizationPct
              ? 'loss'
              : 'neutral'
          }
          sublabel="SIMULATED DEMO DATA • Isolated mode"
          icon={<Layers className="h-4 w-4" aria-hidden="true" />}
        />
        <MetricCard
          label="Total Portfolio Exposure"
          value={formatCurrency(summary.totalExposure)}
          delta="Gross notional"
          deltaTone="neutral"
          sublabel="SIMULATED DEMO DATA • BTC+ETH+PAXG"
          icon={<Layers className="h-4 w-4" aria-hidden="true" />}
        />
        <MetricCard
          label="Active Risk Alerts"
          value={String(summary.activeAlertsCount)}
          delta={tradingLocked ? 'Locked' : 'Monitoring'}
          deltaTone={summary.activeAlertsCount > 0 ? 'loss' : 'profit'}
          sublabel="SIMULATED DEMO DATA • Rule triggers"
          icon={<AlertTriangle className="h-4 w-4" aria-hidden="true" />}
        />
      </section>

      {/* Workspace Tabs */}
      <div
        role="tablist"
        aria-label="Risk Center modules"
        className="flex flex-wrap gap-2 border-b border-[#252c38] pb-3"
      >
        <button
          type="button"
          role="tab"
          aria-selected={activeTab === 'config'}
          onClick={() => setActiveTab('config')}
          className={`rounded-lg border px-3.5 py-2 text-xs font-medium transition-colors ${
            activeTab === 'config'
              ? 'border-[#9fe870]/45 bg-[#9fe870]/12 text-[#9fe870]'
              : 'border-[#252c38] bg-[#13171e] text-slate-400 hover:text-slate-200'
          }`}
        >
          Risk Configuration ({policy.profile})
        </button>

        <button
          type="button"
          role="tab"
          aria-selected={activeTab === 'exposure'}
          onClick={() => setActiveTab('exposure')}
          className={`rounded-lg border px-3.5 py-2 text-xs font-medium transition-colors ${
            activeTab === 'exposure'
              ? 'border-[#9fe870]/45 bg-[#9fe870]/12 text-[#9fe870]'
              : 'border-[#252c38] bg-[#13171e] text-slate-400 hover:text-slate-200'
          }`}
        >
          Portfolio Exposure Monitor
        </button>

        <button
          type="button"
          role="tab"
          aria-selected={activeTab === 'loss_dd'}
          onClick={() => setActiveTab('loss_dd')}
          className={`rounded-lg border px-3.5 py-2 text-xs font-medium transition-colors ${
            activeTab === 'loss_dd'
              ? 'border-[#9fe870]/45 bg-[#9fe870]/12 text-[#9fe870]'
              : 'border-[#252c38] bg-[#13171e] text-slate-400 hover:text-slate-200'
          }`}
        >
          Daily Loss & Drawdown
        </button>

        <button
          type="button"
          role="tab"
          aria-selected={activeTab === 'margin'}
          onClick={() => setActiveTab('margin')}
          className={`rounded-lg border px-3.5 py-2 text-xs font-medium transition-colors ${
            activeTab === 'margin'
              ? 'border-[#9fe870]/45 bg-[#9fe870]/12 text-[#9fe870]'
              : 'border-[#252c38] bg-[#13171e] text-slate-400 hover:text-slate-200'
          }`}
        >
          Margin & Leverage
        </button>

        <button
          type="button"
          role="tab"
          aria-selected={activeTab === 'rules'}
          onClick={() => setActiveTab('rules')}
          className={`rounded-lg border px-3.5 py-2 text-xs font-medium transition-colors ${
            activeTab === 'rules'
              ? 'border-[#9fe870]/45 bg-[#9fe870]/12 text-[#9fe870]'
              : 'border-[#252c38] bg-[#13171e] text-slate-400 hover:text-slate-200'
          }`}
        >
          Rules Engine Preview ({summary.activeAlertsCount} active)
        </button>
      </div>

      {activeTab === 'config' && (
        <RiskConfigPanel
          key={JSON.stringify(policy)}
          activeConfig={policy}
          history={configHistory}
          onApplyConfig={handleApplyConfig}
        />
      )}

      {activeTab === 'exposure' && (
        <Suspense fallback={<LoadingFallback compact label="Loading Portfolio Exposure Monitor..." />}>
          <PortfolioExposureMonitor
            policy={policy}
            portfolioEquityUsd={summary.portfolioEquity}
          />
        </Suspense>
      )}

      {activeTab === 'loss_dd' && (
        <Suspense fallback={<LoadingFallback compact label="Loading Loss & Drawdown Monitor..." />}>
          <LossAndDrawdownMonitor policy={policy} />
        </Suspense>
      )}

      {activeTab === 'margin' && (
        <Suspense fallback={<LoadingFallback compact label="Loading Margin & Leverage Monitor..." />}>
          <MarginAndLeverageMonitor
            policy={policy}
            portfolioEquityUsd={summary.portfolioEquity}
          />
        </Suspense>
      )}

      {activeTab === 'rules' && (
        <Suspense fallback={<LoadingFallback compact label="Loading Rules Engine Preview..." />}>
          <RiskRulesEnginePreview
            policy={policy}
            newEntriesBlocked={newEntriesBlocked}
            tradingLocked={tradingLocked}
            activeRuleTriggers={activeRuleTriggers}
            ruleEvents={ruleEvents}
            onSimulateRule={handleSimulateRule}
            onManualUnlock={handleManualUnlock}
            onResetSimulations={handleResetSimulations}
          />
        </Suspense>
      )}
    </div>
  )
}
