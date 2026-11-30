import type {
  NotificationItem,
  NotificationPreferences,
} from '../types/notifications'

export const INITIAL_NOTIFICATION_PREFS: NotificationPreferences = {
  inAppEnabled: true,
  emailUiEnabled: false,
  browserUiEnabled: false,
  criticalAlerts: true,
  warningAlerts: true,
  informationalAlerts: true,
}

export const INITIAL_NOTIFICATIONS: NotificationItem[] = [
  {
    id: 'NTF-901',
    title: 'Unknown Order State Detected (ORD-503)',
    message:
      'Simulated order ORD-503 (BTC-PERP Stop-Limit) entered UNKNOWN state after simulated ack timeout. Retry is blocked until manual reconciliation completes.',
    category: 'Critical',
    source: 'Unknown Order State',
    timestamp: '2026-11-28 16:10',
    read: false,
    relatedStrategy: 'BTC Trend Momentum v2.4.0',
    relatedOrderId: 'ORD-503',
    relatedRoute: '/orders-executions',
  },
  {
    id: 'NTF-902',
    title: 'Risk Limit Breach Warning: Leverage Cap',
    message:
      'Simulated position POS-906 (BTC-PERP Short @ 3.5x) exceeds the configured 2.0x Balanced risk leverage cap.',
    category: 'Critical',
    source: 'Risk Limit Breach',
    timestamp: '2026-11-28 15:10',
    read: false,
    relatedStrategy: 'BTC Funding Fade v0.9.4',
    relatedOrderId: 'POS-906',
    relatedRoute: '/risk-center',
  },
  {
    id: 'NTF-903',
    title: 'Emergency Risk Action Logged (Simulated)',
    message:
      'Live Trading Preview safety gate blocked simulated PAXG order ORD-505 because Exchange Connection is DISCONNECTED and Execution is DISABLED.',
    category: 'Critical',
    source: 'Emergency Risk Action',
    timestamp: '2026-11-28 13:05',
    read: true,
    relatedStrategy: 'PAXG Volatility Guard v1.3.1',
    relatedOrderId: 'ORD-505',
    relatedRoute: '/live-trading',
  },
  {
    id: 'NTF-904',
    title: 'Market Data Feed Offline / Stale (Demo)',
    message:
      'No real-time market feed is connected. All charts and quotes are operating on deterministic SIMULATED DEMO DATA.',
    category: 'Warning',
    source: 'Market Data Interruption',
    timestamp: '2026-11-28 16:45',
    read: false,
    relatedRoute: '/market-watch',
  },
  {
    id: 'NTF-905',
    title: 'Partial Fill Recorded in Paper Sandbox (ORD-502)',
    message:
      'Simulated order ORD-502 filled 4.00 / 6.50 ETH @ $3,158.00; 2.50 ETH remains resting.',
    category: 'Warning',
    source: 'Order Execution',
    timestamp: '2026-11-28 15:05',
    read: false,
    relatedStrategy: 'ETH Mean Reversion v1.8.2',
    relatedOrderId: 'ORD-502',
    relatedRoute: '/orders-executions',
  },
  {
    id: 'NTF-906',
    title: 'Backend Services Not Connected',
    message:
      'Backend API, Database, Redis, RabbitMQ, and Python Quant Engine are not connected in Phase 1 frontend prototype.',
    category: 'Warning',
    source: 'System Health',
    timestamp: '2026-11-28 09:00',
    read: true,
    relatedRoute: '/audit-monitoring',
  },
  {
    id: 'NTF-907',
    title: 'Live Deployment Review Submitted (Simulated)',
    message:
      'BTC Trend Momentum (v2.4.0) was queued for manual administrator review in the Live Strategy Registry.',
    category: 'Informational',
    source: 'Live Deployment Review',
    timestamp: '2026-11-28 15:10',
    read: true,
    relatedStrategy: 'BTC Trend Momentum v2.4.0',
    relatedRoute: '/live-trading',
  },
  {
    id: 'NTF-908',
    title: 'Strategy Validation Completed: PASS (Demo)',
    message:
      'BTC Trend Momentum (v2.4.0) passed all 11 proposed demo validation checks. Manual review required before Paper Trading activation.',
    category: 'Informational',
    source: 'Strategy Validation',
    timestamp: '2026-11-28 10:15',
    read: true,
    relatedStrategy: 'BTC Trend Momentum v2.4.0',
    relatedRoute: '/strategy-validation',
  },
  {
    id: 'NTF-909',
    title: 'Paper Trading Simulated Entry Filled (ORD-501)',
    message:
      'Paper LONG entry filled for 0.42 BTC @ $90,480.00 in virtual ledger (DEMO DATA).',
    category: 'Informational',
    source: 'Paper Trading',
    timestamp: '2026-11-28 11:20',
    read: true,
    relatedStrategy: 'BTC Trend Momentum v2.4.0',
    relatedOrderId: 'ORD-501',
    relatedRoute: '/paper-trading',
  },
]
