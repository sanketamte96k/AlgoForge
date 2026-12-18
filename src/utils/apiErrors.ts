import { ApiClientError } from '../services/apiClient'

export type DataViewState =
  | 'loading'
  | 'ready'
  | 'empty'
  | 'unauthenticated'
  | 'unauthorized'
  | 'unavailable'
  | 'error'
  | 'not_implemented'
  | 'disconnected'

export function classifyApiError(error: unknown): {
  state: 'unauthenticated' | 'unauthorized' | 'unavailable' | 'error'
  message: string
} {
  if (error instanceof ApiClientError) {
    if (error.status === 401) {
      return { state: 'unauthenticated', message: error.message }
    }
    if (error.status === 403) {
      return { state: 'unauthorized', message: error.message }
    }
    if (error.status === 0) {
      return { state: 'unavailable', message: error.message }
    }
    return { state: 'error', message: error.message }
  }
  return {
    state: 'error',
    message: error instanceof Error && error.message ? error.message : 'Request failed.',
  }
}
