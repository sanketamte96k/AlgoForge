export interface ApiMeta {
  timestampUtc: string
  correlationId?: string | null
}

export interface ApiResponse<T> {
  success: boolean
  data: T
  meta?: ApiMeta | null
}

export interface ApiFieldError {
  field: string
  code?: string
  message: string
}

export interface ApiErrorResponse {
  success: false
  code: string
  message: string
  status: number
  path?: string
  timestampUtc?: string
  correlationId?: string | null
  fieldErrors?: ApiFieldError[]
}

export interface PagedData<T> {
  items: T[]
  page: number
  size: number
  hasNext: boolean
  totalElements: number | null
  totalPages: number | null
}

export interface UserProfileResponse {
  externalUuid: string
  email: string
  username: string
  displayName: string | null
  preferredTimezone: string | null
  accountStatus: string
  roles: string[]
  permissions: string[]
  lastLoginAtUtc: string | null
  createdAtUtc: string | null
}

export interface AuthTokensResponse {
  tokenType: string
  accessToken: string
  accessExpiresAtUtc: string
  refreshToken: string
  refreshExpiresAtUtc: string
  sessionExternalUuid: string
  refreshTokenExternalUuid: string
  user: UserProfileResponse
}
