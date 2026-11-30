import type { ReactNode } from 'react'

interface PageHeaderProps {
  title: string
  description?: string
  badge?: string
  actions?: ReactNode
}

export function PageHeader({
  title,
  description,
  badge,
  actions,
}: PageHeaderProps) {
  return (
    <header className="flex flex-col gap-2.5 border-b border-[#252c38] pb-3.5 sm:flex-row sm:items-center sm:justify-between">
      <div className="min-w-0">
        <div className="flex flex-wrap items-center gap-2">
          <h1 className="text-lg font-semibold tracking-tight text-slate-100 sm:text-xl">
            {title}
          </h1>
          {badge && (
            <span className="inline-flex items-center rounded border border-[#9fe870]/30 bg-[#9fe870]/10 px-2 py-0.5 text-[10px] font-semibold uppercase tracking-wider text-[#9fe870]">
              {badge}
            </span>
          )}
        </div>
        {description && (
          <p className="mt-0.5 text-xs text-slate-400 sm:text-[13px]">{description}</p>
        )}
      </div>
      {actions && (
        <div className="flex shrink-0 flex-wrap items-center gap-2">{actions}</div>
      )}
    </header>
  )
}
