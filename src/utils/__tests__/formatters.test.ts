import { describe, expect, it } from 'vitest'
import {
  formatCurrencyAmount,
  formatInr,
  formatSignedPercent,
  sumDecimalValues,
} from '../formatters'

describe('Exact INR & multi-currency financial formatters', () => {
  it('formats INR amounts with Indian grouping and negative prefixes without floating drift', () => {
    expect(formatInr('10000.00')).toBe('₹10,000.00')
    expect(formatInr(250.5)).toBe('₹250.50')
    expect(formatInr('-120')).toBe('-₹120.00')
    expect(formatInr('123456.78')).toBe('₹1,23,456.78')
    expect(formatInr('250.50', true)).toBe('+₹250.50')
  })

  it('adds decimal values cleanly via integer micro-unit arithmetic', () => {
    expect(sumDecimalValues(['0.10', '0.20'])).toBe('0.30')
    expect(sumDecimalValues(['10000.00', '-120.00', '250.50'])).toBe('10130.50')
  })

  it('preserves USD contract quotes separately from INR settlement amounts', () => {
    expect(formatCurrencyAmount('90500.25', 'USD')).toBe('$90,500.25')
    expect(formatCurrencyAmount('10000', 'INR')).toBe('₹10,000.00')
    expect(formatSignedPercent('-2.35')).toBe('-2.35%')
    expect(formatSignedPercent('4.1')).toBe('+4.10%')
  })
})
