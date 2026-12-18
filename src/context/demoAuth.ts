import { createContext, useContext } from 'react'
import type { AuthTokensResponse, UserProfileResponse } from '../types/api'
import type {
  AuthMode,
  BackendAuthSession,
  SessionClearReason,
} from '../services/authSessionStore'

export interface DemoAuthContextValue {
  isAuthenticated: boolean
  authMode: AuthMode | null
  hasBackendSession: boolean
  session: BackendAuthSession | null
  user: UserProfileResponse | null
  lastClearReason: SessionClearReason | null
  hasPermission: (permission: string) => boolean
  loginWithBackend: (identifier: string, password: string) => Promise<AuthTokensResponse>
  completeDemoLogin: () => void
  logoutDemo: () => void
  logout: () => Promise<void>
}

export const DemoAuthContext = createContext<DemoAuthContextValue | null>(null)

export function useDemoAuth(): DemoAuthContextValue {
  const ctx = useContext(DemoAuthContext)
  if (!ctx) {
    throw new Error('useDemoAuth must be used inside DemoAuthProvider')
  }
  return ctx
}
