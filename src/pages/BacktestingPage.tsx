import { Info } from 'lucide-react'
import { useEffect, useRef, useState } from 'react'
import { PageHeader } from '../components/PageHeader'
import { StatusIndicator } from '../components/StatusIndicator'
import { BacktestConfigPanel } from '../components/backtesting/BacktestConfigPanel'
import { BacktestDetailedAnalysis } from '../components/backtesting/BacktestDetailedAnalysis'
import { BacktestHistoryPanel } from '../components/backtesting/BacktestHistoryPanel'
import { BacktestPerformanceSection } from '../components/backtesting/BacktestPerformanceSection'
import {
  generateSimulatedBacktestReport,
  INITIAL_BACKTEST_CONFIG,
  INITIAL_BACKTEST_HISTORY,
} from '../services/mockBacktestingData'
import type {
  BacktestConfig,
  BacktestExecutionStatus,
  BacktestReport,
} from '../types/backtesting'
import { scrollMainToTop } from '../utils/scroll'

export function BacktestingPage() {
  const [config, setConfig] = useState<BacktestConfig>(INITIAL_BACKTEST_CONFIG)
  const [executionStatus, setExecutionStatus] =
    useState<BacktestExecutionStatus>('Completed')
  const [progressPct, setProgressPct] = useState(100)
  const [history, setHistory] = useState<BacktestReport[]>(
    INITIAL_BACKTEST_HISTORY,
  )
  const [activeReport, setActiveReport] = useState<BacktestReport>(
    INITIAL_BACKTEST_HISTORY[0],
  )

  const timerRef = useRef<number | null>(null)

  const clearRunnerTimer = () => {
    if (timerRef.current !== null) {
      window.clearInterval(timerRef.current)
      timerRef.current = null
    }
  }

  useEffect(() => {
    return () => clearRunnerTimer()
  }, [])

  const handleRunBacktest = () => {
    clearRunnerTimer()

    let reason: string | null = null
    if (!config.startDate || !config.endDate) {
      reason = 'Simulation failed: both start date and end date are required.'
    } else if (config.startDate >= config.endDate) {
      reason = 'Simulation failed: end date must be later than start date.'
    } else if (!Number.isFinite(config.initialCapital) || config.initialCapital <= 0) {
      reason = 'Simulation failed: initial capital must exceed $0.'
    } else if (!Number.isFinite(config.leverage) || config.leverage <= 0 || config.leverage > 25) {
      reason = 'Simulation failed: leverage must be between 0.1x and 25x.'
    } else if (!Number.isFinite(config.riskPerTradePct) || config.riskPerTradePct <= 0) {
      reason = 'Simulation failed: risk per trade must exceed 0%.'
    } else if (!Number.isFinite(config.dailyLossLimitPct) || config.dailyLossLimitPct <= 0) {
      reason = 'Simulation failed: daily loss limit must exceed 0%.'
    } else if (!Number.isFinite(config.maxDrawdownLimitPct) || config.maxDrawdownLimitPct <= 0) {
      reason = 'Simulation failed: max drawdown limit must exceed 0%.'
    } else if (
      !Number.isFinite(config.tradingFeeBps) ||
      config.tradingFeeBps < 0 ||
      !Number.isFinite(config.slippageBps) ||
      config.slippageBps < 0 ||
      !Number.isFinite(config.fundingCostBpsPerDay) ||
      config.fundingCostBpsPerDay < 0
    ) {
      reason = 'Simulation failed: trading fees, slippage, and funding costs cannot be negative.'
    }

    if (reason) {
      const failedReport = generateSimulatedBacktestReport(
        config,
        'Failed',
        reason,
      )
      setExecutionStatus('Failed')
      setProgressPct(100)
      setActiveReport(failedReport)
      setHistory((prev) => [failedReport, ...prev])
      return
    }

    setExecutionStatus('Running')
    setProgressPct(10)

    let current = 10
    const runConfigSnapshot = { ...config }

    timerRef.current = window.setInterval(() => {
      current += 30
      if (current >= 100) {
        clearRunnerTimer()
        const completedReport = generateSimulatedBacktestReport(
          runConfigSnapshot,
          'Completed',
        )
        setProgressPct(100)
        setExecutionStatus('Completed')
        setActiveReport(completedReport)
        setHistory((prev) => [completedReport, ...prev])
      } else {
        setProgressPct(current)
      }
    }, 280)
  }

  const handleCancelBacktest = () => {
    clearRunnerTimer()
    const cancelledReport = generateSimulatedBacktestReport(
      config,
      'Cancelled',
      'Simulation run cancelled by user before completion.',
    )
    setExecutionStatus('Cancelled')
    setProgressPct(0)
    setActiveReport(cancelledReport)
    setHistory((prev) => [cancelledReport, ...prev])
  }

  const handleResetConfig = () => {
    clearRunnerTimer()
    setConfig(INITIAL_BACKTEST_CONFIG)
    setExecutionStatus('Idle')
    setProgressPct(0)
  }

  const handleViewReport = (report: BacktestReport) => {
    clearRunnerTimer()
    setActiveReport(report)
    setConfig(report.config)
    setExecutionStatus(report.status)
    setProgressPct(report.status === 'Completed' || report.status === 'Failed' ? 100 : 0)
    scrollMainToTop()
  }

  return (
    <div className="space-y-4 sm:space-y-5">
      <PageHeader
        title="Backtesting"
        description="Simulate historical strategy configurations, compare risk profiles, and inspect net P&L and drawdown reports."
        badge="SIMULATED DEMO DATA"
        actions={
          <StatusIndicator
            label="Backtest Engine"
            value="Browser Sandbox"
            tone="accent"
          />
        }
      />

      <div className="flex items-center gap-2 rounded-lg border border-[#252c38] bg-[#13171e] px-3.5 py-2.5 text-xs text-slate-400">
        <Info className="h-4 w-4 shrink-0 text-[#9fe870]" aria-hidden="true" />
        <span>
          <strong className="text-slate-200">SIMULATED DEMO DATA:</strong>{' '}
          This frontend preview simulates deterministic backtest metrics without real historical data or a backend engine. Simulated backtests never validate a strategy for live trading.
        </span>
      </div>

      <BacktestConfigPanel
        config={config}
        executionStatus={executionStatus}
        progressPct={progressPct}
        onChangeConfig={setConfig}
        onRunBacktest={handleRunBacktest}
        onCancelBacktest={handleCancelBacktest}
        onResetConfig={handleResetConfig}
      />

      <BacktestPerformanceSection report={activeReport} />

      <BacktestDetailedAnalysis report={activeReport} />

      <BacktestHistoryPanel
        history={history}
        activeReportId={activeReport.id}
        onViewReport={handleViewReport}
      />
    </div>
  )
}
