import {
  Activity,
  Bell,
  Briefcase,
  CheckCircle2,
  ClipboardList,
  FlaskConical,
  History,
  LayoutDashboard,
  LineChart,
  PlaySquare,
  ReceiptText,
  Settings,
  ShieldAlert,
  Zap,
} from 'lucide-react'
import type { NavItem } from '../types/navigation'

export const NAVIGATION_ITEMS: NavItem[] = [
  {
    id: 'overview',
    label: 'Overview',
    path: '/',
    icon: LayoutDashboard,
    section: 'Terminal',
    description:
      'Unified portfolio telemetry, strategy attribution, allocation breakdown, and active exposure summary.',
  },
  {
    id: 'strategies',
    label: 'Strategies',
    path: '/strategies',
    icon: Activity,
    section: 'Terminal',
    description:
      'Manage automated trading rules, signal parameters, pair assignments, and execution states.',
  },
  {
    id: 'market-watch',
    label: 'Market Watch',
    path: '/market-watch',
    icon: LineChart,
    section: 'Terminal',
    description:
      'Monitor BTC, ETH, and PAXG market telemetry alongside simulated net P&L performance curves.',
  },
  {
    id: 'research-lab',
    label: 'Research Lab',
    path: '/research-lab',
    icon: FlaskConical,
    section: 'Research & Testing',
    description:
      'Explore alpha factors, correlation matrices, regime classification, and feature notebooks.',
  },
  {
    id: 'backtesting',
    label: 'Backtesting',
    path: '/backtesting',
    icon: History,
    section: 'Research & Testing',
    description:
      'Evaluate historical strategy simulations with cumulative net P&L and drawdown curves.',
  },
  {
    id: 'strategy-validation',
    label: 'Strategy Validation',
    path: '/strategy-validation',
    icon: CheckCircle2,
    section: 'Research & Testing',
    description:
      'Walk-forward testing, Monte Carlo drawdown checks, and out-of-sample robustness verification.',
  },
  {
    id: 'paper-trading',
    label: 'Paper Trading',
    path: '/paper-trading',
    icon: PlaySquare,
    section: 'Execution',
    description:
      'Run strategies against simulated order books with zero capital at risk before promotion.',
  },
  {
    id: 'live-trading',
    label: 'Live Trading',
    path: '/live-trading',
    icon: Zap,
    section: 'Execution',
    description:
      'Controlled live execution workspace with pre-trade safeguards, kill switches, and capital caps.',
  },
  {
    id: 'positions',
    label: 'Positions',
    path: '/positions',
    icon: Briefcase,
    section: 'Portfolio & Risk',
    description:
      'Track net exposure, entry prices, liquidation buffers, margin utilization, and unrealized P&L.',
  },
  {
    id: 'orders-executions',
    label: 'Orders & Executions',
    path: '/orders-executions',
    icon: ReceiptText,
    section: 'Portfolio & Risk',
    description:
      'Inspect open limit/stop orders, fill history, execution latency, and fee breakdowns.',
  },
  {
    id: 'risk-center',
    label: 'Risk Center',
    path: '/risk-center',
    icon: ShieldAlert,
    section: 'Portfolio & Risk',
    description:
      'Configure daily drawdown circuit breakers, per-asset leverage limits, and exposure caps.',
  },
  {
    id: 'notifications',
    label: 'Notifications',
    path: '/notifications',
    icon: Bell,
    section: 'System',
    description:
      'Centralized alert feed for fills, risk threshold warnings, strategy state changes, and system events.',
  },
  {
    id: 'audit-monitoring',
    label: 'Audit & Monitoring',
    path: '/audit-monitoring',
    icon: ClipboardList,
    section: 'System',
    description:
      'Immutable decision logs, mode transition records, engine telemetry, and diagnostic health checks.',
  },
  {
    id: 'settings',
    label: 'Settings',
    path: '/settings',
    icon: Settings,
    section: 'System',
    description:
      'Configure workspace preferences, display units, notification channels, and security controls.',
  },
]
