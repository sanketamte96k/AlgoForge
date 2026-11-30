import { lazy, Suspense } from 'react'
import { Navigate, Outlet, Route, Routes } from 'react-router-dom'
import { LoadingFallback } from '../components/LoadingFallback'
import { RouteErrorBoundary } from '../components/RouteErrorBoundary'
import { useDemoAuth } from '../context/demoAuth'
import { AppLayout } from '../layouts/AppLayout'

const LoginPage = lazy(() =>
  import('../pages/LoginPage').then((m) => ({ default: m.LoginPage })),
)

const OverviewPage = lazy(() =>
  import('../pages/OverviewPage').then((m) => ({ default: m.OverviewPage })),
)
const StrategiesPage = lazy(() =>
  import('../pages/StrategiesPage').then((m) => ({ default: m.StrategiesPage })),
)
const MarketWatchPage = lazy(() =>
  import('../pages/MarketWatchPage').then((m) => ({
    default: m.MarketWatchPage,
  })),
)
const ResearchLabPage = lazy(() =>
  import('../pages/ResearchLabPage').then((m) => ({
    default: m.ResearchLabPage,
  })),
)
const BacktestingPage = lazy(() =>
  import('../pages/BacktestingPage').then((m) => ({
    default: m.BacktestingPage,
  })),
)
const StrategyValidationPage = lazy(() =>
  import('../pages/StrategyValidationPage').then((m) => ({
    default: m.StrategyValidationPage,
  })),
)
const PaperTradingPage = lazy(() =>
  import('../pages/PaperTradingPage').then((m) => ({
    default: m.PaperTradingPage,
  })),
)
const LiveTradingPage = lazy(() =>
  import('../pages/LiveTradingPage').then((m) => ({
    default: m.LiveTradingPage,
  })),
)
const PositionsPage = lazy(() =>
  import('../pages/PositionsPage').then((m) => ({ default: m.PositionsPage })),
)
const OrdersExecutionsPage = lazy(() =>
  import('../pages/OrdersExecutionsPage').then((m) => ({
    default: m.OrdersExecutionsPage,
  })),
)
const RiskCenterPage = lazy(() =>
  import('../pages/RiskCenterPage').then((m) => ({
    default: m.RiskCenterPage,
  })),
)
const NotificationsPage = lazy(() =>
  import('../pages/NotificationsPage').then((m) => ({
    default: m.NotificationsPage,
  })),
)
const AuditMonitoringPage = lazy(() =>
  import('../pages/AuditMonitoringPage').then((m) => ({
    default: m.AuditMonitoringPage,
  })),
)
const SettingsPage = lazy(() =>
  import('../pages/SettingsPage').then((m) => ({ default: m.SettingsPage })),
)

function RequireDemoAuth() {
  const { isAuthenticated } = useDemoAuth()
  if (!isAuthenticated) {
    return <Navigate to="/login" replace />
  }
  return <Outlet />
}

function RedirectIfAuthenticated() {
  const { isAuthenticated } = useDemoAuth()
  if (isAuthenticated) {
    return <Navigate to="/" replace />
  }
  return <Outlet />
}

export function AppRoutes() {
  const { isAuthenticated } = useDemoAuth()

  return (
    <Routes>
      <Route element={<RedirectIfAuthenticated />}>
        <Route
          path="/login"
          element={
            <RouteErrorBoundary>
              <Suspense
                fallback={
                  <div className="flex min-h-dvh items-center justify-center bg-[#0b0d10] p-6">
                    <div className="w-full max-w-md">
                      <LoadingFallback compact label="Loading Sign In..." />
                    </div>
                  </div>
                }
              >
                <LoginPage />
              </Suspense>
            </RouteErrorBoundary>
          }
        />
      </Route>

      <Route element={<RequireDemoAuth />}>
        <Route element={<AppLayout />}>
        <Route
          path="/"
          element={
            <Suspense fallback={<LoadingFallback label="Loading Overview..." />}>
              <OverviewPage />
            </Suspense>
          }
        />
        <Route
          path="/strategies"
          element={
            <Suspense fallback={<LoadingFallback label="Loading Strategies..." />}>
              <StrategiesPage />
            </Suspense>
          }
        />
        <Route
          path="/market-watch"
          element={
            <Suspense fallback={<LoadingFallback label="Loading Market Watch..." />}>
              <MarketWatchPage />
            </Suspense>
          }
        />
        <Route
          path="/research-lab"
          element={
            <Suspense fallback={<LoadingFallback label="Loading Research Lab..." />}>
              <ResearchLabPage />
            </Suspense>
          }
        />
        <Route
          path="/backtesting"
          element={
            <Suspense fallback={<LoadingFallback label="Loading Backtesting..." />}>
              <BacktestingPage />
            </Suspense>
          }
        />
        <Route
          path="/strategy-validation"
          element={
            <Suspense
              fallback={<LoadingFallback label="Loading Strategy Validation..." />}
            >
              <StrategyValidationPage />
            </Suspense>
          }
        />
        <Route
          path="/paper-trading"
          element={
            <Suspense fallback={<LoadingFallback label="Loading Paper Trading..." />}>
              <PaperTradingPage />
            </Suspense>
          }
        />
        <Route
          path="/live-trading"
          element={
            <Suspense fallback={<LoadingFallback label="Loading Live Trading..." />}>
              <LiveTradingPage />
            </Suspense>
          }
        />
        <Route
          path="/positions"
          element={
            <Suspense fallback={<LoadingFallback label="Loading Positions..." />}>
              <PositionsPage />
            </Suspense>
          }
        />
        <Route
          path="/orders-executions"
          element={
            <Suspense
              fallback={<LoadingFallback label="Loading Orders & Executions..." />}
            >
              <OrdersExecutionsPage />
            </Suspense>
          }
        />
        <Route
          path="/risk-center"
          element={
            <Suspense fallback={<LoadingFallback label="Loading Risk Center..." />}>
              <RiskCenterPage />
            </Suspense>
          }
        />
        <Route
          path="/notifications"
          element={
            <Suspense fallback={<LoadingFallback label="Loading Notifications..." />}>
              <NotificationsPage />
            </Suspense>
          }
        />
        <Route
          path="/audit-monitoring"
          element={
            <Suspense
              fallback={<LoadingFallback label="Loading Audit & Monitoring..." />}
            >
              <AuditMonitoringPage />
            </Suspense>
          }
        />
        <Route
          path="/settings"
          element={
            <Suspense fallback={<LoadingFallback label="Loading Settings..." />}>
              <SettingsPage />
            </Suspense>
          }
        />
        </Route>
      </Route>
      <Route
        path="*"
        element={<Navigate to={isAuthenticated ? '/' : '/login'} replace />}
      />
    </Routes>
  )
}
