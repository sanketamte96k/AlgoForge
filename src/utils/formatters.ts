import type { NotificationRecord } from '../types/notifications'

const IST_TIMEZONE = 'Asia/Kolkata'
const DECIMAL_SCALE = 8
const SCALE_FACTOR = 100_000_000n

const istDateTimeFormatter = new Intl.DateTimeFormat('en-IN', {
  timeZone: IST_TIMEZONE,
  day: '2-digit',
  month: 'short',
  year: 'numeric',
  hour: '2-digit',
  minute: '2-digit',
  second: '2-digit',
  hour12: false,
})

const inrIntegerGrouping = new Intl.NumberFormat('en-IN')
const usdIntegerGrouping = new Intl.NumberFormat('en-US')

export type DecimalInput = number | string | null | undefined

/**
 * Parses a decimal string or number into scaled integer micro-units (10^8) using BigInt
 * so summation and comparisons never suffer binary floating-point rounding drift.
 */
export function parseDecimalScaled(value: DecimalInput): bigint | null {
  if (value === null || value === undefined || value === '') {
    return null
  }
  const raw = typeof value === 'number' ? (Number.isFinite(value) ? String(value) : '') : value.trim()
  if (!raw) {
    return null
  }
  const match = /^([+-])?(\d+)(?:\.(\d+))?(?:[eE]([+-]?\d+))?$/.exec(raw)
  if (!match) {
    return null
  }
  const sign = match[1] === '-' ? -1n : 1n
  const intPart = match[2]
  const fracPart = match[3] ?? ''
  const exp = match[4] ? Number.parseInt(match[4], 10) : 0
  if (!Number.isFinite(exp) || Math.abs(exp) > 18) {
    return null
  }

  let digits = `${intPart}${fracPart}`
  let fracLen = fracPart.length - exp
  if (fracLen < 0) {
    digits = `${digits}${'0'.repeat(-fracLen)}`
    fracLen = 0
  }
  if (fracLen > DECIMAL_SCALE) {
    // Round half-up using exact integer remainder instead of float
    const keep = digits.slice(0, digits.length - (fracLen - DECIMAL_SCALE))
    const nextDigit = digits[digits.length - (fracLen - DECIMAL_SCALE)] ?? '0'
    let scaled = BigInt(keep || '0')
    if (nextDigit >= '5') {
      scaled += 1n
    }
    return sign * scaled
  }
  const padded = `${digits}${'0'.repeat(DECIMAL_SCALE - fracLen)}`
  return sign * BigInt(padded || '0')
}

export function sumDecimalValues(values: DecimalInput[]): string {
  let total = 0n
  for (const val of values) {
    const parsed = parseDecimalScaled(val)
    if (parsed !== null) {
      total += parsed
    }
  }
  return scaledToDecimalString(total, 2)
}

export function scaledToDecimalString(scaled: bigint, fractionDigits = 2): string {
  const negative = scaled < 0n
  const absScaled = negative ? -scaled : scaled
  const shift = BigInt(10 ** Math.max(0, DECIMAL_SCALE - fractionDigits))
  const half = shift / 2n
  const rounded = shift > 1n ? (absScaled + half) / shift : absScaled
  const denom = BigInt(10 ** fractionDigits)
  const whole = rounded / denom
  const frac = fractionDigits > 0 ? (rounded % denom).toString().padStart(fractionDigits, '0') : ''
  const body = fractionDigits > 0 ? `${whole.toString()}.${frac}` : whole.toString()
  if (negative && rounded > 0n) {
    return `-${body}`
  }
  return body
}

function splitFormattedParts(
  value: DecimalInput,
  fractionDigits = 2,
): { negative: boolean; zero: boolean; intText: string; fracText: string } | null {
  const scaled = parseDecimalScaled(value)
  if (scaled === null) {
    return null
  }
  const negative = scaled < 0n
  const absScaled = negative ? -scaled : scaled
  const shift = BigInt(10 ** Math.max(0, DECIMAL_SCALE - fractionDigits))
  const half = shift / 2n
  const rounded = shift > 1n ? (absScaled + half) / shift : absScaled
  const denom = BigInt(10 ** fractionDigits)
  const whole = rounded / denom
  const frac = rounded % denom
  return {
    negative: negative && rounded > 0n,
    zero: rounded === 0n,
    intText: whole.toString(),
    fracText: fractionDigits > 0 ? frac.toString().padStart(fractionDigits, '0') : '',
  }
}

export function formatInr(value: DecimalInput, showSign = false, fractionDigits = 2): string {
  const parts = splitFormattedParts(value, fractionDigits)
  if (!parts) {
    return '—'
  }
  const grouped = inrIntegerGrouping.format(BigInt(parts.intText))
  const numberBody = fractionDigits > 0 ? `${grouped}.${parts.fracText}` : grouped
  if (parts.negative) {
    return `-₹${numberBody}`
  }
  if (showSign && !parts.zero) {
    return `+₹${numberBody}`
  }
  return `₹${numberBody}`
}

export function formatCurrencyAmount(
  value: DecimalInput,
  currency: string | null | undefined = 'INR',
  showSign = false,
  fractionDigits = 2,
): string {
  const normalized = (currency || 'INR').trim().toUpperCase()
  if (normalized === 'INR') {
    return formatInr(value, showSign, fractionDigits)
  }

  const parts = splitFormattedParts(value, fractionDigits)
  if (!parts) {
    return '—'
  }
  const grouped = usdIntegerGrouping.format(BigInt(parts.intText))
  const numberBody = fractionDigits > 0 ? `${grouped}.${parts.fracText}` : grouped
  const prefix = normalized === 'USD' ? '$' : `${normalized} `

  if (parts.negative) {
    return `-${prefix}${numberBody}`
  }
  if (showSign && !parts.zero) {
    return `+${prefix}${numberBody}`
  }
  return `${prefix}${numberBody}`
}

export function formatCurrency(value: DecimalInput, showSign = false): string {
  return formatInr(value, showSign, 2)
}

export function formatDecimalQuantity(value: DecimalInput, maxDecimals = 6): string {
  const scaled = parseDecimalScaled(value)
  if (scaled === null) {
    return '—'
  }
  const negative = scaled < 0n
  const absScaled = negative ? -scaled : scaled
  const whole = absScaled / SCALE_FACTOR
  const frac = (absScaled % SCALE_FACTOR)
    .toString()
    .padStart(DECIMAL_SCALE, '0')
    .slice(0, maxDecimals)
    .replace(/0+$/, '')
  const prefix = negative && absScaled > 0n ? '-' : ''
  return frac ? `${prefix}${whole.toString()}.${frac}` : `${prefix}${whole.toString()}`
}

export function formatSignedPercent(value: DecimalInput): string {
  const parts = splitFormattedParts(value, 2)
  if (!parts) {
    return '—'
  }
  const body = `${parts.intText}.${parts.fracText}%`
  if (parts.negative) return `-${body}`
  if (!parts.zero) return `+${body}`
  return body
}

export function isDecimalNegative(value: DecimalInput): boolean {
  const scaled = parseDecimalScaled(value)
  return scaled !== null && scaled < 0n
}

export function isDecimalPositive(value: DecimalInput): boolean {
  const scaled = parseDecimalScaled(value)
  return scaled !== null && scaled > 0n
}

export function toChartNumber(value: DecimalInput): number {
  const scaled = parseDecimalScaled(value)
  if (scaled === null) {
    return 0
  }
  return Number(scaledToDecimalString(scaled, 2))
}

export function formatNotificationTimestampIst(isoUtc: string | null | undefined): string {
  if (!isoUtc) {
    return '—'
  }
  const date = new Date(isoUtc)
  if (Number.isNaN(date.getTime())) {
    return '—'
  }
  return `${istDateTimeFormatter.format(date)} IST`
}

export function formatInrAmount(value: number | string | null | undefined): string | null {
  if (value === null || value === undefined || value === '') {
    return null
  }
  const formatted = formatInr(value, false, 2)
  return formatted === '—' ? null : formatted
}

export function parseNotificationMetadata(
  metadataJson: string | null | undefined,
): Record<string, unknown> | null {
  if (!metadataJson || !metadataJson.trim()) {
    return null
  }
  try {
    const parsed: unknown = JSON.parse(metadataJson)
    if (!parsed || typeof parsed !== 'object' || Array.isArray(parsed)) {
      return null
    }
    return parsed as Record<string, unknown>
  } catch {
    return null
  }
}

export function extractBackendInrValues(
  metadata: Record<string, unknown> | null,
): Array<{ label: string; formatted: string }> {
  if (!metadata) {
    return []
  }
  const results: Array<{ label: string; formatted: string }> = []
  for (const [key, rawValue] of Object.entries(metadata)) {
    if (!/inr/i.test(key)) {
      continue
    }
    if (typeof rawValue !== 'number' && typeof rawValue !== 'string') {
      continue
    }
    const formatted = formatInrAmount(rawValue)
    if (formatted) {
      results.push({ label: key, formatted })
    }
  }
  return results
}

export function deriveRelatedRoute(
  record: Pick<
    NotificationRecord,
    | 'eventSource'
    | 'paperTradingSessionUuid'
    | 'paperOrderUuid'
    | 'orderUuid'
    | 'riskEventUuid'
    | 'strategyVersionUuid'
  >,
): string {
  if (record.riskEventUuid || record.eventSource === 'RISK') {
    return '/risk-center'
  }
  if (record.paperOrderUuid || record.paperTradingSessionUuid || record.eventSource === 'PAPER') {
    return '/paper-trading'
  }
  if (record.orderUuid) {
    return '/orders-executions'
  }
  if (
    record.strategyVersionUuid ||
    record.eventSource === 'STRATEGY' ||
    record.eventSource === 'RESEARCH'
  ) {
    return '/strategy-validation'
  }
  if (record.eventSource === 'SECURITY') {
    return '/audit-monitoring'
  }
  return '/notifications'
}
