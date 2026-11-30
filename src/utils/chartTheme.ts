export const CHART_GRID_COLOR = '#202733'
export const CHART_AXIS_COLOR = '#64748b'
export const CHART_ZERO_LINE_COLOR = '#323c4c'

export const CHART_TOOLTIP_STYLE = {
  backgroundColor: '#0f1217',
  borderColor: '#323c4c',
  borderRadius: '8px',
  fontSize: '12px',
  color: '#f1f5f9',
  boxShadow: '0 10px 25px rgba(0, 0, 0, 0.45)',
} as const

export const CHART_CURSOR_LINE = {
  stroke: '#323c4c',
  strokeDasharray: '3 3',
} as const

export const CHART_CURSOR_BAR = {
  fill: 'rgba(148, 163, 184, 0.06)',
} as const

export const CHART_MARGIN_DEFAULT = {
  top: 10,
  right: 14,
  left: 2,
  bottom: 2,
} as const

export function formatUsdAxisTick(v: number): string {
  if (v < 0) return `-$${Math.abs(v).toLocaleString('en-US')}`
  return `$${v.toLocaleString('en-US')}`
}
