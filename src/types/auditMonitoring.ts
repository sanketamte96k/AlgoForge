export type AuditSeverity = 'Critical' | 'Warning' | 'Info'

export type AuditCategory =
  | 'Authentication'
  | 'Strategy Creation and Modification'
  | 'Strategy Version Changes'
  | 'Backtesting'
  | 'Validation'
  | 'Paper Trading'
  | 'Deployment Reviews'
  | 'Risk Configuration'
  | 'Risk Events'
  | 'Orders and Executions'
  | 'Manual Exits'
  | 'Emergency Actions'
  | 'System Events'

export interface AuditEventRecord {
  id: string
  timestamp: string
  category: AuditCategory
  severity: AuditSeverity
  actor: string
  action: string
  relatedEntity: string
  relatedStrategyVersion?: string
  relatedOrderOrPosition?: string
  result: 'Success (Demo)' | 'Blocked (Demo)' | 'Warning (Demo)' | 'Not Implemented'
  details: string
  previousValue?: string
  newValue?: string
}

export interface SystemServiceStatusItem {
  id: string
  name: string
  status: 'Running (Browser)' | 'Not Connected' | 'Demo / Offline'
  tone: 'success' | 'danger' | 'warning'
  detail: string
}

export interface SystemIncidentRecord {
  id: string
  timestamp: string
  type:
    | 'Connection interruption'
    | 'Stale market data'
    | 'Failed operation'
    | 'Risk lock event'
    | 'Unknown order event'
    | 'Recovery event'
    | 'Service warning'
  severity: 'Critical' | 'Warning' | 'Info'
  service: string
  summary: string
}
