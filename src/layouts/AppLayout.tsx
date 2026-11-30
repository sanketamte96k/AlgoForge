import { motion } from 'framer-motion'
import { useEffect, useRef, useState } from 'react'
import { Outlet, useLocation } from 'react-router-dom'
import { RouteErrorBoundary } from '../components/RouteErrorBoundary'
import { Sidebar } from '../components/Sidebar'
import { Topbar } from '../components/Topbar'
import type { TradingMode } from '../types/trading'

export function AppLayout() {
  const [sidebarCollapsed, setSidebarCollapsed] = useState(false)
  const [mobileMenuOpen, setMobileMenuOpen] = useState(false)
  const [tradingMode, setTradingMode] = useState<TradingMode>('paper')
  const location = useLocation()
  const mainRef = useRef<HTMLElement>(null)

  useEffect(() => {
    mainRef.current?.scrollTo({ top: 0 })
  }, [location.pathname])

  return (
    <div className="flex h-dvh min-h-screen w-full flex-col overflow-hidden bg-[#0b0d10] text-slate-100">
      <Topbar
        tradingMode={tradingMode}
        onChangeMode={setTradingMode}
        onOpenMobileMenu={() => setMobileMenuOpen(true)}
      />

      <div className="flex min-h-0 flex-1 overflow-hidden">
        <Sidebar
          collapsed={sidebarCollapsed}
          mobileOpen={mobileMenuOpen}
          onToggleCollapse={() => setSidebarCollapsed((prev) => !prev)}
          onCloseMobile={() => setMobileMenuOpen(false)}
        />

        <main
          id="main-scroll-container"
          ref={mainRef}
          className="scrollbar-stable min-w-0 flex-1 overflow-y-auto overflow-x-hidden bg-[#0b0d10]"
        >
          <motion.div
            key={location.pathname}
            initial={{ opacity: 0 }}
            animate={{ opacity: 1 }}
            transition={{ duration: 0.14, ease: 'easeOut' }}
            className="mx-auto w-full max-w-[1680px] px-3.5 py-4 sm:px-5 sm:py-5"
          >
            <RouteErrorBoundary key={location.pathname}>
              <Outlet context={{ tradingMode }} />
            </RouteErrorBoundary>
          </motion.div>
        </main>
      </div>
    </div>
  )
}
