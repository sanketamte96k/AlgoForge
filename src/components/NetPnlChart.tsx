import { Info } from 'lucide-react'
import { useId } from 'react'
import {
  Area,
  AreaChart,
  CartesianGrid,
  ReferenceLine,
  ResponsiveContainer,
  Tooltip,
  XAxis,
  YAxis,
} from 'recharts'
import {
  CHART_AXIS_COLOR,
  CHART_CURSOR_LINE,
  CHART_GRID_COLOR,
  CHART_MARGIN_DEFAULT,
  CHART_TOOLTIP_STYLE,
  CHART_ZERO_LINE_COLOR,
  formatInrAxisTick,
} from '../utils/chartTheme'
import { formatCurrencyAmount } from '../utils/formatters'

export interface NetPnlPoint {
  date: string
  netPnl: number
}

interface NetPnlChartProps {
  data: NetPnlPoint[]
  currency?: string
  strokeColor?: string
  heightClassName?: string
  tooltipLabel?: string
  emptyMessage?: string
}

export function NetPnlChart({
  data,
  currency = 'INR',
  strokeColor = '#9fe870',
  heightClassName = 'h-80',
  tooltipLabel = 'Net P&L',
  emptyMessage = 'Insufficient Net P&L history — no daily trading settlements recorded yet.',
}: NetPnlChartProps) {
  const rawId = useId()
  const gradientId = `net-pnl-fill-${rawId.replaceAll(':', '')}`

  if (data.length === 0) {
    return (
      <div
        className={`flex ${heightClassName} w-full flex-col items-center justify-center gap-2 rounded-xl border border-dashed border-[#252c38] bg-[#0b0d10]/60 px-6 text-center text-xs text-slate-400`}
      >
        <Info className="h-4 w-4 text-slate-500" aria-hidden="true" />
        <p className="max-w-md">{emptyMessage}</p>
      </div>
    )
  }

  return (
    <div className={`${heightClassName} w-full`}>
      <ResponsiveContainer width="100%" height="100%">
        <AreaChart data={data} margin={CHART_MARGIN_DEFAULT}>
          <defs>
            <linearGradient id={gradientId} x1="0" y1="0" x2="0" y2="1">
              <stop offset="5%" stopColor={strokeColor} stopOpacity={0.26} />
              <stop offset="95%" stopColor={strokeColor} stopOpacity={0} />
            </linearGradient>
          </defs>
          <CartesianGrid
            stroke={CHART_GRID_COLOR}
            strokeDasharray="3 3"
            vertical={false}
          />
          <XAxis
            dataKey="date"
            stroke={CHART_AXIS_COLOR}
            fontSize={11}
            tickLine={false}
            axisLine={false}
            minTickGap={24}
          />
          <YAxis
            width={68}
            stroke={CHART_AXIS_COLOR}
            fontSize={11}
            tickLine={false}
            axisLine={false}
            tickFormatter={formatInrAxisTick}
          />
          <ReferenceLine y={0} stroke={CHART_ZERO_LINE_COLOR} strokeDasharray="2 2" />
          <Tooltip
            cursor={CHART_CURSOR_LINE}
            contentStyle={CHART_TOOLTIP_STYLE}
            formatter={(val) => [
              formatCurrencyAmount(Number(val), currency, true),
              tooltipLabel,
            ]}
          />
          <Area
            type="monotone"
            dataKey="netPnl"
            stroke={strokeColor}
            strokeWidth={2}
            fill={`url(#${gradientId})`}
            activeDot={{ r: 4, fill: strokeColor, stroke: '#0b0d10', strokeWidth: 2 }}
          />
        </AreaChart>
      </ResponsiveContainer>
    </div>
  )
}
