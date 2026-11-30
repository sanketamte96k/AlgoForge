import { createContext, useContext } from 'react'

export interface DemoAuthContextValue {
  isAuthenticated: boolean
  completeDemoLogin: () => void
  logoutDemo: () => void
}

export const DEMO_SESSION_STORAGE_KEY = 'signalforge_crypto_demo_session_v1'

export const DemoAuthContext = createContext<DemoAuthContextValue | null>(null)

export function useDemoAuth(): DemoAuthContextValue {
  const ctx = useContext(DemoAuthContext)
  if (!ctx) {
    throw new Error('useDemoAuth must be used within a DemoAuthProvider.')
  }
  return ctx
}
