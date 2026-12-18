const DEFAULT_WS_PATH = '/ws/notifications'

function trimTrailingSlash(value: string): string {
  return value.replace(/\/+$/, '')
}

function normalizeLeadingSlash(path: string): string {
  return path.startsWith('/') ? path : `/${path}`
}

export interface RuntimeEnvOverrides {
  VITE_API_BASE_URL?: string
  VITE_WS_URL?: string
  VITE_WS_NOTIFICATIONS_ENABLED?: string
}

function readEnvOverrides(overrides?: RuntimeEnvOverrides): RuntimeEnvOverrides {
  if (overrides) {
    return overrides
  }
  return {
    VITE_API_BASE_URL: import.meta.env.VITE_API_BASE_URL,
    VITE_WS_URL: import.meta.env.VITE_WS_URL,
    VITE_WS_NOTIFICATIONS_ENABLED: import.meta.env.VITE_WS_NOTIFICATIONS_ENABLED,
  }
}

export function getApiBaseUrl(overrides?: RuntimeEnvOverrides): string {
  const raw = readEnvOverrides(overrides).VITE_API_BASE_URL?.trim()
  if (!raw) {
    return ''
  }
  return trimTrailingSlash(raw)
}

export function buildApiUrl(path: string, overrides?: RuntimeEnvOverrides): string {
  const normalizedPath = normalizeLeadingSlash(path)
  const baseUrl = getApiBaseUrl(overrides)
  return baseUrl ? `${baseUrl}${normalizedPath}` : normalizedPath
}

export function isWebSocketFeatureEnabled(overrides?: RuntimeEnvOverrides): boolean {
  const raw = readEnvOverrides(overrides).VITE_WS_NOTIFICATIONS_ENABLED?.trim().toLowerCase()
  if (!raw) {
    return true
  }
  return raw !== 'false' && raw !== '0' && raw !== 'off'
}

export function getNotificationWebSocketUrl(
  overrides?: RuntimeEnvOverrides,
  locationOverride?: Pick<Location, 'protocol' | 'host'>,
): string {
  const configured = readEnvOverrides(overrides).VITE_WS_URL?.trim()
  if (configured) {
    return configured
  }

  const apiBase = getApiBaseUrl(overrides)
  if (apiBase && /^https?:\/\//i.test(apiBase)) {
    const wsBase = apiBase.replace(/^http:/i, 'ws:').replace(/^https:/i, 'wss:')
    return `${wsBase}${DEFAULT_WS_PATH}`
  }

  const loc =
    locationOverride ??
    (typeof window !== 'undefined' && window.location ? window.location : null)

  if (loc && loc.host) {
    const wsProtocol = loc.protocol === 'https:' ? 'wss:' : 'ws:'
    return `${wsProtocol}//${loc.host}${DEFAULT_WS_PATH}`
  }

  return `ws://127.0.0.1:8080${DEFAULT_WS_PATH}`
}
