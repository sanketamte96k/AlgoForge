export function formatCurrency(value: number, showSign = false): string {
  const abs = Math.abs(value)
  const formatted = abs.toLocaleString('en-US', {
    minimumFractionDigits: 2,
    maximumFractionDigits: 2,
  })

  if (value < 0) {
    return `-$${formatted}`
  }
  if (showSign && value > 0) {
    return `+$${formatted}`
  }
  return `$${formatted}`
}

export function formatSignedPercent(value: number): string {
  const abs = Math.abs(value).toFixed(2)
  if (value > 0) return `+${abs}%`
  if (value < 0) return `-${abs}%`
  return `${abs}%`
}
