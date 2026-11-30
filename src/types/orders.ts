export type OrderLifecycleState =
  | 'CREATED'
  | 'SUBMITTED'
  | 'ACKNOWLEDGED'
  | 'PARTIALLY_FILLED'
  | 'FILLED'
  | 'REJECTED'
  | 'CANCELLED'
  | 'EXPIRED'
  | 'UNKNOWN'

export type OrderTradingMode = 'Paper' | 'Live Preview'

export type OrderInstrument = 'BTC' | 'ETH' | 'PAXG'

export type OrderDirection = 'Long' | 'Short'

export type OrderKind = 'Market' | 'Limit' | 'Stop-Limit' | 'Stop-Market'

export type ReconciliationStatus =
  | 'Synced'
  | 'Awaiting Reconciliation'
  | 'Mismatch Detected'
  | 'Resolved (Demo)'

export type ExecutionEventType =
  | 'Order created'
  | 'Order submitted'
  | 'Acknowledged'
  | 'Partial fill'
  | 'Full fill'
  | 'Rejected'
  | 'Cancelled'
  | 'Expired'
  | 'UNKNOWN state'
  | 'Reconciliation completed'

export interface OrderLifecycleStep {
  state: OrderLifecycleState
  timestamp: string
  detail: string
}

export interface OrderFillSlice {
  id: string
  timestamp: string
  qty: number
  price: number
  feeUsd: number
  slippageBps: number
}

export interface ManagedOrder {
  id: string
  tradingMode: OrderTradingMode
  strategyName: string
  strategyVersion: string
  instrument: OrderInstrument
  pair: string
  direction: OrderDirection
  intent: 'Entry' | 'Exit'
  orderType: OrderKind
  quantity: number
  quantityUnit: string
  filledQuantity: number
  remainingQuantity: number
  requestedPrice: number
  simulatedAvgFillPrice: number | null
  feesUsd: number
  slippageBps: number
  slippageUsd: number
  latencyMs: number
  status: OrderLifecycleState
  createdTime: string
  createdDate: string
  updatedTime: string
  relatedPositionId: string | null
  rejectionReason?: string
  reconciliationStatus: ReconciliationStatus
  duplicateWarning?: string
  mismatchDetail?: string
  lifecycle: OrderLifecycleStep[]
  fills: OrderFillSlice[]
  auditNotes: string[]
}

export interface ExecutionEventRecord {
  id: string
  timestamp: string
  orderId: string
  instrument: OrderInstrument
  eventType: ExecutionEventType
  severity: 'info' | 'success' | 'warning' | 'danger'
  detail: string
}
