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
  formatUsdAxisTick,
} from '../utils/chartTheme'
import { formatCurrency } from '../utils/formatters'

interface NetPnlPoint {
  date: string
  netPnl: number
}

interface NetPnlChartProps {
  data: NetPnlPoint[]
  strokeColor?: string
  heightClassName?: string
  tooltipLabel?: string
}

export function NetPnlChart({
  data,
  strokeColor = '#9fe870',
  heightClassName = 'h-80',
  tooltipLabel = 'Net P&L (Demo)',
}: NetPnlChartProps) {
  const rawId = useId()
  const gradientId = `net-pnl-fill-${rawId.replaceAll(':', '')}`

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
            width={58}
            stroke={CHART_AXIS_COLOR}
            fontSize={11}
            tickLine={false}
            axisLine={false}
            tickFormatter={formatUsdAxisTick}
          />
          <ReferenceLine y={0} stroke={CHART_ZERO_LINE_COLOR} strokeDasharray="2 2" />
          <Tooltip
            cursor={CHART_CURSOR_LINE}
            contentStyle={CHART_TOOLTIP_STYLE}
            formatter={(val) => [formatCurrency(Number(val), true), tooltipLabel]}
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
