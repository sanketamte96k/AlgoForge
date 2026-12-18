import { buildApiUrl } from '../config/runtimeConfig'
import type {
  ApiErrorResponse,
  ApiFieldError,
  ApiResponse,
  AuthTokensResponse,
  UserProfileResponse,
} from '../types/api'
import { authSessionStore } from './authSessionStore'

export class ApiClientError extends Error {
  readonly status: number
  readonly code: string
  readonly fieldErrors: ApiFieldError[]
  readonly correlationId: string | null

  constructor(options: {
    message: string
    status: number
    code: string
    fieldErrors?: ApiFieldError[]
    correlationId?: string | null
  }) {
    super(options.message)
    this.name = 'ApiClientError'
    this.status = options.status
    this.code = options.code
    this.fieldErrors = options.fieldErrors ?? []
    this.correlationId = options.correlationId ?? null
  }
}

export interface ApiRequestOptions {
  method?: 'GET' | 'POST' | 'PUT' | 'PATCH' | 'DELETE'
  body?: unknown
  query?: Record<string, string | number | boolean | null | undefined>
  headers?: Record<string, string>
  signal?: AbortSignal
  skipAuth?: boolean
  _retried?: boolean
}

let inFlightRefresh: Promise<AuthTokensResponse | null> | null = null

function appendQueryParams(
  url: string,
  query?: Record<string, string | number | boolean | null | undefined>,
): string {
  if (!query) {
    return url
  }
  const params = new URLSearchParams()
  for (const [key, value] of Object.entries(query)) {
    if (value !== undefined && value !== null && value !== '') {
      params.set(key, String(value))
    }
  }
  const qs = params.toString()
  if (!qs) {
    return url
  }
  return url.includes('?') ? `${url}&${qs}` : `${url}?${qs}`
}

async function parseJsonSafely(response: Response): Promise<unknown> {
  const text = await response.text()
  if (!text) {
    return null
  }
  try {
    return JSON.parse(text) as unknown
  } catch {
    return null
  }
}

function toApiClientError(status: number, payload: unknown, fallbackMessage: string): ApiClientError {
  if (payload && typeof payload === 'object' && 'code' in payload && 'message' in payload) {
    const err = payload as Partial<ApiErrorResponse>
    return new ApiClientError({
      message: typeof err.message === 'string' && err.message ? err.message : fallbackMessage,
      status: typeof err.status === 'number' ? err.status : status,
      code: typeof err.code === 'string' && err.code ? err.code : `HTTP_${status}`,
      fieldErrors: Array.isArray(err.fieldErrors) ? err.fieldErrors : [],
      correlationId: err.correlationId ?? null,
    })
  }

  const code =
    status === 401
      ? 'UNAUTHORIZED'
      : status === 403
        ? 'FORBIDDEN'
        : status === 404
          ? 'NOT_FOUND'
          : status >= 500
            ? 'SERVER_ERROR'
            : `HTTP_${status}`

  return new ApiClientError({
    message: fallbackMessage,
    status,
    code,
  })
}

async function executeRefresh(): Promise<AuthTokensResponse | null> {
  const snapshot = authSessionStore.getSnapshot()
  const refreshToken = snapshot.session?.refreshToken
  if (!refreshToken || !authSessionStore.isRefreshTokenUsable()) {
    authSessionStore.clearSession('expired')
    return null
  }

  try {
    const response = await fetch(buildApiUrl('/api/v1/auth/refresh'), {
      method: 'POST',
      headers: {
        Accept: 'application/json',
        'Content-Type': 'application/json',
      },
      body: JSON.stringify({ refreshToken }),
    })
    const payload = await parseJsonSafely(response)
    if (!response.ok || !payload || typeof payload !== 'object' || !('data' in payload)) {
      authSessionStore.clearSession(response.status === 401 ? 'revoked' : 'expired')
      return null
    }
    const envelope = payload as ApiResponse<AuthTokensResponse>
    if (!envelope.success || !envelope.data?.accessToken) {
      authSessionStore.clearSession('expired')
      return null
    }
    authSessionStore.setBackendSession(envelope.data)
    return envelope.data
  } catch {
    // Preserve session only on transient network failure during background refresh? No: let caller report network error cleanly
    return null
  }
}

export async function refreshAccessToken(): Promise<AuthTokensResponse | null> {
  if (!inFlightRefresh) {
    inFlightRefresh = executeRefresh().finally(() => {
      inFlightRefresh = null
    })
  }
  return inFlightRefresh
}

export async function apiRequest<T>(path: string, options: ApiRequestOptions = {}): Promise<T> {
  const method = options.method ?? 'GET'
  const skipAuth = options.skipAuth ?? false

  if (!skipAuth) {
    const snapshot = authSessionStore.getSnapshot()
    if (
      snapshot.mode === 'backend' &&
      snapshot.session &&
      !authSessionStore.isAccessTokenUsable()
    ) {
      if (authSessionStore.isRefreshTokenUsable()) {
        await refreshAccessToken()
      } else {
        authSessionStore.clearSession('expired')
        throw new ApiClientError({
          message: 'Your session has expired. Please sign in again.',
          status: 401,
          code: 'SESSION_EXPIRED',
        })
      }
    }
  }

  const snapshotAfterRefresh = authSessionStore.getSnapshot()
  const headers: Record<string, string> = {
    Accept: 'application/json',
    ...options.headers,
  }
  if (options.body !== undefined) {
    headers['Content-Type'] = 'application/json'
  }
  if (!skipAuth && snapshotAfterRefresh.mode === 'backend' && snapshotAfterRefresh.session) {
    const tokenType = snapshotAfterRefresh.session.tokenType || 'Bearer'
    headers.Authorization = `${tokenType} ${snapshotAfterRefresh.session.accessToken}`
  }

  const url = appendQueryParams(buildApiUrl(path), options.query)

  let response: Response
  try {
    response = await fetch(url, {
      method,
      headers,
      body: options.body !== undefined ? JSON.stringify(options.body) : undefined,
      signal: options.signal,
    })
  } catch (error) {
    if (error instanceof DOMException && error.name === 'AbortError') {
      throw error
    }
    throw new ApiClientError({
      message: 'Unable to reach the AlgoForge backend API. Check your connection or backend server status.',
      status: 0,
      code: 'NETWORK_ERROR',
    })
  }

  const payload = await parseJsonSafely(response)

  if (
    response.status === 401 &&
    !skipAuth &&
    !options._retried &&
    path !== '/api/v1/auth/login' &&
    path !== '/api/v1/auth/refresh'
  ) {
    const refreshed = await refreshAccessToken()
    if (refreshed) {
      return apiRequest<T>(path, { ...options, _retried: true })
    }
    if (authSessionStore.getSnapshot().mode === 'backend') {
      authSessionStore.clearSession('revoked')
    }
  } else if (response.status === 401 && !skipAuth && path !== '/api/v1/auth/login') {
    if (authSessionStore.getSnapshot().mode === 'backend') {
      authSessionStore.clearSession('revoked')
    }
  }

  if (!response.ok) {
    throw toApiClientError(
      response.status,
      payload,
      response.statusText || `Request failed with HTTP ${response.status}`,
    )
  }

  if (!payload || typeof payload !== 'object' || !('data' in payload)) {
    throw new ApiClientError({
      message: 'Unexpected response format returned by the server.',
      status: response.status,
      code: 'INVALID_RESPONSE',
    })
  }

  const envelope = payload as ApiResponse<T>
  if (!envelope.success) {
    throw toApiClientError(response.status, payload, 'Server rejected the request.')
  }

  return envelope.data
}

export const authApi = {
  async login(identifier: string, password: string): Promise<AuthTokensResponse> {
    const tokens = await apiRequest<AuthTokensResponse>('/api/v1/auth/login', {
      method: 'POST',
      body: { identifier, password },
      skipAuth: true,
    })
    authSessionStore.setBackendSession(tokens)
    return tokens
  },

  async logout(): Promise<void> {
    const snapshot = authSessionStore.getSnapshot()
    const refreshToken = snapshot.session?.refreshToken ?? null
    try {
      if (snapshot.mode === 'backend' && snapshot.session?.accessToken) {
        await apiRequest<{ status: string }>('/api/v1/auth/logout', {
          method: 'POST',
          body: refreshToken ? { refreshToken } : undefined,
        })
      }
    } catch {
      // Clear local session regardless of server/network reachability on logout
    } finally {
      authSessionStore.clearSession('logout')
    }
  },

  async fetchCurrentUser(): Promise<UserProfileResponse> {
    const profile = await apiRequest<UserProfileResponse>('/api/v1/auth/me', {
      method: 'GET',
    })
    authSessionStore.updateUserProfile(profile)
    return profile
  },
}
