import { useCallback, useEffect, useMemo, useState, type ReactNode } from 'react'
import { authApi } from '../services/apiClient'
import {
  authSessionStore,
  type AuthSessionSnapshot,
} from '../services/authSessionStore'
import { DemoAuthContext } from './demoAuth'

export function DemoAuthProvider({ children }: { children: ReactNode }) {
  const [snapshot, setSnapshot] = useState<AuthSessionSnapshot>(() =>
    authSessionStore.getSnapshot(),
  )

  useEffect(() => {
    const unsubscribe = authSessionStore.subscribe((nextSnapshot) => {
      setSnapshot(nextSnapshot)
    })

    const onStorageSync = () => {
      setSnapshot(authSessionStore.syncFromStorage())
    }
    window.addEventListener('storage', onStorageSync)

    return () => {
      unsubscribe()
      window.removeEventListener('storage', onStorageSync)
    }
  }, [])

  const loginWithBackend = useCallback(async (identifier: string, password: string) => {
    return authApi.login(identifier, password)
  }, [])

  const completeDemoLogin = useCallback(() => {
    authSessionStore.setDemoSession()
  }, [])

  const logout = useCallback(async () => {
    await authApi.logout()
  }, [])

  const logoutDemo = useCallback(() => {
    void authApi.logout()
  }, [])

  const hasPermission = useCallback(
    (permission: string) => {
      if (snapshot.mode !== 'backend' || !snapshot.session) {
        return false
      }
      const userPermissions = snapshot.session.user?.permissions ?? []
      return userPermissions.includes(permission)
    },
    [snapshot.mode, snapshot.session],
  )

  const value = useMemo(
    () => ({
      isAuthenticated: snapshot.mode !== null,
      authMode: snapshot.mode,
      hasBackendSession: snapshot.mode === 'backend' && Boolean(snapshot.session?.accessToken),
      session: snapshot.session,
      user: snapshot.session?.user ?? null,
      lastClearReason: snapshot.lastClearReason,
      hasPermission,
      loginWithBackend,
      completeDemoLogin,
      logoutDemo,
      logout,
    }),
    [snapshot, hasPermission, loginWithBackend, completeDemoLogin, logoutDemo, logout],
  )

  return <DemoAuthContext.Provider value={value}>{children}</DemoAuthContext.Provider>
}
