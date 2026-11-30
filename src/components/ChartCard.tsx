import type { ReactNode } from 'react'

interface ChartCardProps {
  title: string
  subtitle?: string
  badge?: string
  action?: ReactNode
  children: ReactNode
  className?: string
  bodyClassName?: string
}

export function ChartCard({
  title,
  subtitle,
  badge,
  action,
  children,
  className = '',
  bodyClassName = '',
}: ChartCardProps) {
  return (
    <section
      className={`flex flex-col rounded-xl border border-[#252c38] bg-[#13171e] ${className}`}
    >
      <div className="flex flex-wrap items-center justify-between gap-2 border-b border-[#252c38] px-4 py-2.5">
        <div className="min-w-0">
          <div className="flex flex-wrap items-center gap-2">
            <h2 className="text-[13px] font-semibold text-slate-100">{title}</h2>
            {badge && (
              <span className="rounded border border-[#252c38] bg-[#181d26] px-1.5 py-0.5 text-[10px] font-medium uppercase tracking-wider text-slate-400">
                {badge}
              </span>
            )}
          </div>
          {subtitle && (
            <p className="mt-0.5 text-[11px] text-slate-400">{subtitle}</p>
          )}
        </div>
        {action && <div className="flex shrink-0 items-center gap-2">{action}</div>}
      </div>
      <div className={`flex-1 p-3 sm:p-3.5 ${bodyClassName}`}>{children}</div>
    </section>
  )
}
