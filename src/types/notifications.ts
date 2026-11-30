export type NotificationSeverity = 'Critical' | 'Warning' | 'Informational'

export type NotificationSource =
  | 'Strategy Validation'
  | 'Paper Trading'
  | 'Live Deployment Review'
  | 'Order Execution'
  | 'Unknown Order State'
  | 'Risk Limit Breach'
  | 'Emergency Risk Action'
  | 'Market Data Interruption'
  | 'System Health'

export interface NotificationItem {
  id: string
  title: string
  message: string
  category: NotificationSeverity
  source: NotificationSource
  timestamp: string
  read: boolean
  relatedStrategy?: string
  relatedOrderId?: string
  relatedRoute?: string
}

export interface NotificationPreferences {
  inAppEnabled: boolean
  emailUiEnabled: boolean
  browserUiEnabled: boolean
  criticalAlerts: boolean
  warningAlerts: boolean
  informationalAlerts: boolean
}
