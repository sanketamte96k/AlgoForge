import type { AuthTokensResponse, UserProfileResponse } from '../types/api'

export type AuthMode = 'backend' | 'demo'

export type SessionClearReason = 'logout' | 'expired' | 'revoked' | 'reset'

export interface BackendAuthSession {
  tokenType: string
  accessToken: string
  accessExpiresAtUtc: string
  refreshToken: string
  refreshExpiresAtUtc: string
  sessionExternalUuid: string
  refreshTokenExternalUuid: string
  user: UserProfileResponse
}

export interface AuthSessionSnapshot {
  mode: AuthMode | null
  session: BackendAuthSession | null
  lastClearReason: SessionClearReason | null
}

const BACKEND_SESSION_STORAGE_KEY = 'signalforge_crypto_auth_session_v1'
const DEMO_SESSION_STORAGE_KEY = 'signalforge_crypto_demo_session_v1'
const ACCESS_EXPIRY_SKEW_MS = 15_000

function isValidBackendSession(candidate: unknown): candidate is BackendAuthSession {
  if (!candidate || typeof candidate !== 'object') {
    return false
  }
  const obj = candidate as Partial<BackendAuthSession>
  return (
    typeof obj.accessToken === 'string' &&
    obj.accessToken.length > 0 &&
    typeof obj.refreshToken === 'string' &&
    obj.refreshToken.length > 0 &&
    typeof obj.accessExpiresAtUtc === 'string' &&
    typeof obj.refreshExpiresAtUtc === 'string' &&
    Boolean(obj.user) &&
    typeof obj.user?.externalUuid === 'string'
  )
}

function readInitialSnapshot(): AuthSessionSnapshot {
  if (typeof window === 'undefined') {
    return { mode: null, session: null, lastClearReason: null }
  }

  try {
    const rawBackend = window.sessionStorage.getItem(BACKEND_SESSION_STORAGE_KEY)
    if (rawBackend) {
      const parsed: unknown = JSON.parse(rawBackend)
      if (isValidBackendSession(parsed)) {
        return { mode: 'backend', session: parsed, lastClearReason: null }
      }
      window.sessionStorage.removeItem(BACKEND_SESSION_STORAGE_KEY)
    }
  } catch {
    try {
      window.sessionStorage.removeItem(BACKEND_SESSION_STORAGE_KEY)
    } catch {
      // ignore restricted storage failures
    }
  }

  try {
    if (window.sessionStorage.getItem(DEMO_SESSION_STORAGE_KEY) === 'active') {
      return { mode: 'demo', session: null, lastClearReason: null }
    }
  } catch {
    // ignore restricted storage failures
  }

  return { mode: null, session: null, lastClearReason: null }
}

export function isTimestampExpired(isoUtc: string | null | undefined, skewMs = 0): boolean {
  if (!isoUtc) {
    return true
  }
  const parsed = Date.parse(isoUtc)
  if (Number.isNaN(parsed)) {
    return true
  }
  return parsed - skewMs <= Date.now()
}

type SnapshotListener = (snapshot: AuthSessionSnapshot) => void

let currentSnapshot: AuthSessionSnapshot = readInitialSnapshot()
const listeners = new Set<SnapshotListener>()

function persistSnapshot(snapshot: AuthSessionSnapshot): void {
  if (typeof window === 'undefined') {
    return
  }
  try {
    if (snapshot.mode === 'backend' && snapshot.session) {
      window.sessionStorage.setItem(BACKEND_SESSION_STORAGE_KEY, JSON.stringify(snapshot.session))
      window.sessionStorage.removeItem(DEMO_SESSION_STORAGE_KEY)
    } else if (snapshot.mode === 'demo') {
      window.sessionStorage.removeItem(BACKEND_SESSION_STORAGE_KEY)
      window.sessionStorage.setItem(DEMO_SESSION_STORAGE_KEY, 'active')
    } else {
      window.sessionStorage.removeItem(BACKEND_SESSION_STORAGE_KEY)
      window.sessionStorage.removeItem(DEMO_SESSION_STORAGE_KEY)
    }
  } catch {
    // ignore storage errors in private/restricted browser environments
  }
}

function notifyListeners(): void {
  for (const listener of listeners) {
    listener(currentSnapshot)
  }
}

export const authSessionStore = {
  getSnapshot(): AuthSessionSnapshot {
    return currentSnapshot
  },

  subscribe(listener: SnapshotListener): () => void {
    listeners.add(listener)
    return () => {
      listeners.delete(listener)
    }
  },

  setBackendSession(tokens: AuthTokensResponse): void {
    const session: BackendAuthSession = {
      tokenType: tokens.tokenType || 'Bearer',
      accessToken: tokens.accessToken,
      accessExpiresAtUtc: tokens.accessExpiresAtUtc,
      refreshToken: tokens.refreshToken,
      refreshExpiresAtUtc: tokens.refreshExpiresAtUtc,
      sessionExternalUuid: tokens.sessionExternalUuid,
      refreshTokenExternalUuid: tokens.refreshTokenExternalUuid,
      user: tokens.user,
    }
    currentSnapshot = {
      mode: 'backend',
      session,
      lastClearReason: null,
    }
    persistSnapshot(currentSnapshot)
    notifyListeners()
  },

  updateUserProfile(user: UserProfileResponse): void {
    if (currentSnapshot.mode !== 'backend' || !currentSnapshot.session) {
      return
    }
    currentSnapshot = {
      ...currentSnapshot,
      session: {
        ...currentSnapshot.session,
        user,
      },
    }
    persistSnapshot(currentSnapshot)
    notifyListeners()
  },

  setDemoSession(): void {
    currentSnapshot = {
      mode: 'demo',
      session: null,
      lastClearReason: null,
    }
    persistSnapshot(currentSnapshot)
    notifyListeners()
  },

  clearSession(reason: SessionClearReason = 'logout'): void {
    currentSnapshot = {
      mode: null,
      session: null,
      lastClearReason: reason,
    }
    persistSnapshot(currentSnapshot)
    notifyListeners()
  },

  isAccessTokenUsable(skewMs = ACCESS_EXPIRY_SKEW_MS): boolean {
    const session = currentSnapshot.session
    if (currentSnapshot.mode !== 'backend' || !session) {
      return false
    }
    return !isTimestampExpired(session.accessExpiresAtUtc, skewMs)
  },

  isRefreshTokenUsable(): boolean {
    const session = currentSnapshot.session
    if (currentSnapshot.mode !== 'backend' || !session) {
      return false
    }
    return !isTimestampExpired(session.refreshExpiresAtUtc, 0)
  },

  syncFromStorage(): AuthSessionSnapshot {
    currentSnapshot = readInitialSnapshot()
    notifyListeners()
    return currentSnapshot
  },
}
