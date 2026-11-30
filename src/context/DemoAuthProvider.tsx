import { useCallback, useMemo, useState, type ReactNode } from 'react'
import { DEMO_SESSION_STORAGE_KEY, DemoAuthContext } from './demoAuth'

function readInitialDemoSession(): boolean {
  try {
    return window.sessionStorage.getItem(DEMO_SESSION_STORAGE_KEY) === 'active'
  } catch {
    return false
  }
}

export function DemoAuthProvider({ children }: { children: ReactNode }) {
  const [isAuthenticated, setIsAuthenticated] = useState<boolean>(
    readInitialDemoSession,
  )

  const completeDemoLogin = useCallback(() => {
    try {
      window.sessionStorage.setItem(DEMO_SESSION_STORAGE_KEY, 'active')
    } catch {
      // Ignore restricted browser storage environments
    }
    setIsAuthenticated(true)
  }, [])

  const logoutDemo = useCallback(() => {
    try {
      window.sessionStorage.removeItem(DEMO_SESSION_STORAGE_KEY)
    } catch {
      // Ignore restricted browser storage environments
    }
    setIsAuthenticated(false)
  }, [])

  const value = useMemo(
    () => ({
      isAuthenticated,
      completeDemoLogin,
      logoutDemo,
    }),
    [isAuthenticated, completeDemoLogin, logoutDemo],
  )

  return (
    <DemoAuthContext.Provider value={value}>{children}</DemoAuthContext.Provider>
  )
}
