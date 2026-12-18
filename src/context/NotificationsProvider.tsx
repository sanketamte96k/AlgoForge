import {
  useCallback,
  useEffect,
  useMemo,
  useRef,
  useState,
  type ReactNode,
} from 'react'
import { ApiClientError, refreshAccessToken } from '../services/apiClient'
import { authSessionStore } from '../services/authSessionStore'
import { notificationApi } from '../services/notificationApi'
import {
  NotificationWebSocketClient,
  type NotificationWebSocketOptions,
} from '../services/notificationWebSocketClient'
import type {
  NotificationPreferenceRecord,
  NotificationRecord,
  UpdateNotificationPreferenceRequest,
  WebSocketConnectionStatus,
  WebSocketNotificationMessage,
} from '../types/notifications'
import { useDemoAuth } from './demoAuth'
import {
  mergePreferencesWithCanonical,
  NotificationsContext,
  type NotificationCategoryFilter,
  type NotificationReadFilter,
  type NotificationsContextValue,
} from './notificationsContext'

const DEFAULT_PAGE_SIZE = 20
const MAX_RECENT_ITEMS = 8

function wsMessageToRecord(
  msg: WebSocketNotificationMessage,
  userExternalUuid: string,
): NotificationRecord {
  return {
    externalUuid: msg.notificationId,
    userExternalUuid,
    templateCode: msg.templateCode,
    category: msg.category,
    eventSource: msg.eventSource,
    title: msg.title,
    message: msg.message,
    metadataJson: null,
    isRead: false,
    readAtUtc: null,
    deletedAtUtc: null,
    idempotencyKey: msg.deduplicationKey,
    correlationId: msg.correlationId,
    strategyVersionUuid: msg.strategyVersionUuid,
    orderUuid: msg.orderUuid,
    paperTradingSessionUuid: msg.paperTradingSessionUuid,
    paperOrderUuid: msg.paperOrderUuid,
    riskEventUuid: msg.riskEventUuid,
    createdAtUtc: msg.createdAtUtc,
  }
}

function matchesFeedFilters(
  item: NotificationRecord,
  readFilter: NotificationReadFilter,
  categoryFilter: NotificationCategoryFilter,
): boolean {
  if (readFilter === 'unread' && item.isRead) {
    return false
  }
  if (readFilter === 'read' && !item.isRead) {
    return false
  }
  if (categoryFilter !== 'ALL' && item.category !== categoryFilter) {
    return false
  }
  return true
}

function formatApiError(error: unknown, fallback: string): string {
  if (error instanceof ApiClientError) {
    if (error.fieldErrors.length > 0) {
      return `${error.message} (${error.fieldErrors.map((f) => `${f.field}: ${f.message}`).join('; ')})`
    }
    return error.message
  }
  if (error instanceof Error && error.message) {
    return error.message
  }
  return fallback
}

export interface NotificationsProviderProps {
  children: ReactNode
  createWebSocketClient?: (
    options: NotificationWebSocketOptions,
  ) => NotificationWebSocketClient
}

export function NotificationsProvider({
  children,
  createWebSocketClient,
}: NotificationsProviderProps) {
  const { hasBackendSession, user, hasPermission } = useDemoAuth()
  const canReadNotifications = hasBackendSession && hasPermission('NOTIFICATION_READ')
  const canManageNotifications = hasBackendSession && hasPermission('NOTIFICATION_MANAGE')

  const [items, setItems] = useState<NotificationRecord[]>([])
  const [recentItems, setRecentItems] = useState<NotificationRecord[]>([])
  const [unreadCount, setUnreadCount] = useState(0)
  const [page, setPageState] = useState(0)
  const [size, setSizeState] = useState(DEFAULT_PAGE_SIZE)
  const [hasNext, setHasNext] = useState(false)
  const [totalElements, setTotalElements] = useState<number | null>(null)
  const [totalPages, setTotalPages] = useState<number | null>(null)
  const [pendingLiveWhilePaginated, setPendingLiveWhilePaginated] = useState(0)
  const [readFilter, setReadFilterState] = useState<NotificationReadFilter>('all')
  const [categoryFilter, setCategoryFilterState] =
    useState<NotificationCategoryFilter>('ALL')
  const [isLoadingFeed, setIsLoadingFeed] = useState(false)
  const [isLoadingPreferences, setIsLoadingPreferences] = useState(false)
  const [isMutating, setIsMutating] = useState(false)
  const [feedError, setFeedError] = useState<string | null>(null)
  const [preferencesError, setPreferencesError] = useState<string | null>(null)
  const [actionError, setActionError] = useState<string | null>(null)
  const [wsStatus, setWsStatus] = useState<WebSocketConnectionStatus>('disconnected')
  const [wsStatusDetail, setWsStatusDetail] = useState<string | null>(null)
  const [preferences, setPreferences] = useState<NotificationPreferenceRecord[]>([])

  const wsClientRef = useRef<NotificationWebSocketClient | null>(null)
  const createWsClientRef = useRef(createWebSocketClient)
  const feedSeqRef = useRef(0)
  const unreadEpochRef = useRef(0)
  const seenNotificationIdsRef = useRef<Set<string>>(new Set())
  const seenDedupKeysRef = useRef<Set<string>>(new Set())
  const deletedNotificationIdsRef = useRef<Set<string>>(new Set())
  const wsRecordsByIdRef = useRef<
    Map<string, { record: NotificationRecord; epoch: number }>
  >(new Map())

  const itemsRef = useRef<NotificationRecord[]>([])
  const pageRef = useRef(page)
  const sizeRef = useRef(size)
  const readFilterRef = useRef(readFilter)
  const categoryFilterRef = useRef(categoryFilter)
  const userUuidRef = useRef(user?.externalUuid ?? '')

  useEffect(() => {
    createWsClientRef.current = createWebSocketClient
    itemsRef.current = items
    pageRef.current = page
    sizeRef.current = size
    readFilterRef.current = readFilter
    categoryFilterRef.current = categoryFilter
    userUuidRef.current = user?.externalUuid ?? ''
  }, [
    createWebSocketClient,
    items,
    page,
    size,
    readFilter,
    categoryFilter,
    user?.externalUuid,
  ])

  const resetAllState = useCallback(() => {
    feedSeqRef.current += 1
    unreadEpochRef.current += 1
    seenNotificationIdsRef.current.clear()
    seenDedupKeysRef.current.clear()
    deletedNotificationIdsRef.current.clear()
    wsRecordsByIdRef.current.clear()
    setItems([])
    setRecentItems([])
    setUnreadCount(0)
    setPageState(0)
    setHasNext(false)
    setTotalElements(null)
    setTotalPages(null)
    setPendingLiveWhilePaginated(0)
    setFeedError(null)
    setPreferencesError(null)
    setActionError(null)
    setPreferences([])
    setIsLoadingFeed(false)
    setIsLoadingPreferences(false)
    setIsMutating(false)
    setWsStatus('disconnected')
    setWsStatusDetail(null)
  }, [])

  // Clear notification state via external auth store subscription when session clears/rotates user
  useEffect(() => {
    let previousUserUuid = authSessionStore.getSnapshot().session?.user?.externalUuid ?? null
    return authSessionStore.subscribe((snapshot) => {
      const nextUserUuid =
        snapshot.mode === 'backend' ? (snapshot.session?.user?.externalUuid ?? null) : null
      if (!nextUserUuid || nextUserUuid !== previousUserUuid) {
        previousUserUuid = nextUserUuid
        resetAllState()
      }
    })
  }, [resetAllState])

  const refreshFeedAndUnreadCount = useCallback(async () => {
    if (!canReadNotifications) {
      return
    }
    const seq = ++feedSeqRef.current
    const startEpoch = unreadEpochRef.current
    const currentPage = pageRef.current
    const currentSize = sizeRef.current
    const currentReadFilter = readFilterRef.current
    const currentCategoryFilter = categoryFilterRef.current

    setIsLoadingFeed(true)
    setFeedError(null)

    try {
      const isReadParam =
        currentReadFilter === 'all' ? undefined : currentReadFilter === 'read'
      const categoryParam =
        currentCategoryFilter === 'ALL' ? undefined : currentCategoryFilter

      const [feedResult, unreadResult] = await Promise.all([
        notificationApi.getFeed({
          page: currentPage,
          size: currentSize,
          isRead: isReadParam,
          category: categoryParam,
        }),
        notificationApi.getUnreadCount(),
      ])

      if (seq !== feedSeqRef.current) {
        return
      }

      const mergedPageItems = feedResult.items.map((serverItem) => {
        seenNotificationIdsRef.current.add(serverItem.externalUuid)
        if (serverItem.idempotencyKey) {
          seenDedupKeysRef.current.add(serverItem.idempotencyKey)
        }
        const localOverride = wsRecordsByIdRef.current.get(serverItem.externalUuid)
        if (localOverride && localOverride.epoch > startEpoch) {
          return {
            ...serverItem,
            ...localOverride.record,
            metadataJson: serverItem.metadataJson ?? localOverride.record.metadataJson,
          }
        }
        return serverItem
      })

      let finalItems = mergedPageItems.filter(
        (item) => !deletedNotificationIdsRef.current.has(item.externalUuid),
      )

      if (currentPage === 0) {
        const presentIds = new Set(finalItems.map((i) => i.externalUuid))
        const newerLiveItems: NotificationRecord[] = []
        for (const entry of wsRecordsByIdRef.current.values()) {
          if (
            entry.epoch > startEpoch &&
            !presentIds.has(entry.record.externalUuid) &&
            !deletedNotificationIdsRef.current.has(entry.record.externalUuid) &&
            matchesFeedFilters(entry.record, currentReadFilter, currentCategoryFilter)
          ) {
            newerLiveItems.push(entry.record)
          }
        }
        newerLiveItems.sort(
          (a, b) => Date.parse(b.createdAtUtc) - Date.parse(a.createdAtUtc),
        )
        if (newerLiveItems.length > 0) {
          finalItems = [...newerLiveItems, ...finalItems]
        }
        setPendingLiveWhilePaginated(0)
      }

      setItems(finalItems)
      if (currentPage === 0 && currentReadFilter === 'all' && currentCategoryFilter === 'ALL') {
        setRecentItems(finalItems.slice(0, MAX_RECENT_ITEMS))
      } else {
        setRecentItems((prev) => {
          if (prev.length > 0) {
            return prev
          }
          return finalItems.slice(0, MAX_RECENT_ITEMS)
        })
      }

      setHasNext(feedResult.hasNext)
      setTotalElements(feedResult.totalElements)
      setTotalPages(feedResult.totalPages)

      if (unreadEpochRef.current === startEpoch) {
        setUnreadCount(Math.max(0, unreadResult.unreadCount))
      }
    } catch (error) {
      if (seq === feedSeqRef.current) {
        setFeedError(formatApiError(error, 'Failed to load notifications.'))
      }
    } finally {
      if (seq === feedSeqRef.current) {
        setIsLoadingFeed(false)
      }
    }
  }, [canReadNotifications])

  const loadPreferences = useCallback(async () => {
    if (!canReadNotifications) {
      return
    }
    setIsLoadingPreferences(true)
    setPreferencesError(null)
    try {
      const serverPrefs = await notificationApi.listPreferences()
      setPreferences(mergePreferencesWithCanonical(serverPrefs))
    } catch (error) {
      setPreferencesError(
        formatApiError(error, 'Failed to load notification preferences.'),
      )
    } finally {
      setIsLoadingPreferences(false)
    }
  }, [canReadNotifications])

  const handleIncomingWebSocketNotification = useCallback(
    (msg: WebSocketNotificationMessage): boolean => {
      if (!msg.notificationId) {
        return false
      }
      if (deletedNotificationIdsRef.current.has(msg.notificationId)) {
        return true
      }

      const alreadySeenById = seenNotificationIdsRef.current.has(msg.notificationId)
      const alreadySeenByDedupKey =
        Boolean(msg.deduplicationKey) &&
        seenDedupKeysRef.current.has(msg.deduplicationKey as string)

      if (alreadySeenById || alreadySeenByDedupKey) {
        return true
      }

      const nextEpoch = ++unreadEpochRef.current
      const record = wsMessageToRecord(msg, userUuidRef.current)

      seenNotificationIdsRef.current.add(record.externalUuid)
      if (record.idempotencyKey) {
        seenDedupKeysRef.current.add(record.idempotencyKey)
      }
      wsRecordsByIdRef.current.set(record.externalUuid, { record, epoch: nextEpoch })

      setUnreadCount((prev) => prev + 1)
      setRecentItems((prev) => {
        const withoutDup = prev.filter((item) => item.externalUuid !== record.externalUuid)
        return [record, ...withoutDup].slice(0, MAX_RECENT_ITEMS)
      })

      const activePage = pageRef.current
      const activeReadFilter = readFilterRef.current
      const activeCategoryFilter = categoryFilterRef.current

      if (activePage === 0) {
        if (matchesFeedFilters(record, activeReadFilter, activeCategoryFilter)) {
          setItems((prev) => {
            if (prev.some((item) => item.externalUuid === record.externalUuid)) {
              return prev
            }
            return [record, ...prev]
          })
          setTotalElements((prev) => (prev === null ? null : prev + 1))
        }
      } else {
        setPendingLiveWhilePaginated((prev) => prev + 1)
      }

      return true
    },
    [],
  )

  useEffect(() => {
    if (!canReadNotifications) {
      wsClientRef.current?.disconnect()
      wsClientRef.current = null
      return
    }

    const clientOptions: NotificationWebSocketOptions = {
      onNotification: handleIncomingWebSocketNotification,
      onStatusChange: (status, detail) => {
        setWsStatus(status)
        setWsStatusDetail(detail ?? null)
      },
      onConnected: ({ isReconnect }) => {
        if (isReconnect) {
          void refreshFeedAndUnreadCount()
        }
      },
      onAuthFailure: (reason) => {
        setWsStatusDetail(reason)
        void (async () => {
          const refreshed = await refreshAccessToken()
          if (refreshed && authSessionStore.getSnapshot().mode === 'backend') {
            wsClientRef.current?.connect()
          } else if (authSessionStore.getSnapshot().mode === 'backend') {
            authSessionStore.clearSession('revoked')
          }
        })()
      },
    }

    const wsClient = createWsClientRef.current
      ? createWsClientRef.current(clientOptions)
      : new NotificationWebSocketClient(clientOptions)

    wsClientRef.current = wsClient
    wsClient.connect()
    void Promise.resolve().then(() => {
      if (wsClientRef.current === wsClient) {
        void refreshFeedAndUnreadCount()
        void loadPreferences()
      }
    })

    return () => {
      wsClient.disconnect()
      if (wsClientRef.current === wsClient) {
        wsClientRef.current = null
      }
    }
  }, [
    canReadNotifications,
    handleIncomingWebSocketNotification,
    loadPreferences,
    refreshFeedAndUnreadCount,
  ])

  const setPage = useCallback(
    (nextPage: number) => {
      const clamped = Math.max(0, nextPage)
      pageRef.current = clamped
      setPageState(clamped)
      if (clamped === 0) {
        setPendingLiveWhilePaginated(0)
      }
      void refreshFeedAndUnreadCount()
    },
    [refreshFeedAndUnreadCount],
  )

  const setPageSize = useCallback(
    (nextSize: number) => {
      const clamped = Math.min(100, Math.max(1, nextSize))
      sizeRef.current = clamped
      pageRef.current = 0
      setSizeState(clamped)
      setPageState(0)
      setPendingLiveWhilePaginated(0)
      void refreshFeedAndUnreadCount()
    },
    [refreshFeedAndUnreadCount],
  )

  const setReadFilter = useCallback(
    (nextFilter: NotificationReadFilter) => {
      readFilterRef.current = nextFilter
      pageRef.current = 0
      setReadFilterState(nextFilter)
      setPageState(0)
      setPendingLiveWhilePaginated(0)
      void refreshFeedAndUnreadCount()
    },
    [refreshFeedAndUnreadCount],
  )

  const setCategoryFilter = useCallback(
    (nextCategory: NotificationCategoryFilter) => {
      categoryFilterRef.current = nextCategory
      pageRef.current = 0
      setCategoryFilterState(nextCategory)
      setPageState(0)
      setPendingLiveWhilePaginated(0)
      void refreshFeedAndUnreadCount()
    },
    [refreshFeedAndUnreadCount],
  )

  const fetchNotificationDetail = useCallback(async (externalUuid: string) => {
    const detail = await notificationApi.getNotification(externalUuid)
    setItems((prev) =>
      prev.map((item) => (item.externalUuid === externalUuid ? detail : item)),
    )
    return detail
  }, [])

  const markAsRead = useCallback(async (externalUuid: string) => {
    setIsMutating(true)
    setActionError(null)
    try {
      const existingItem =
        itemsRef.current.find((i) => i.externalUuid === externalUuid) ??
        wsRecordsByIdRef.current.get(externalUuid)?.record
      const wasUnread = existingItem ? !existingItem.isRead : false

      const updated = await notificationApi.markAsRead(externalUuid)
      const epoch = ++unreadEpochRef.current
      wsRecordsByIdRef.current.set(externalUuid, { record: updated, epoch })

      setItems((prev) => {
        if (readFilterRef.current === 'unread') {
          return prev.filter((item) => item.externalUuid !== externalUuid)
        }
        return prev.map((item) =>
          item.externalUuid === externalUuid ? updated : item,
        )
      })
      setRecentItems((prev) =>
        prev.map((item) => (item.externalUuid === externalUuid ? updated : item)),
      )

      if (wasUnread) {
        setUnreadCount((prev) => Math.max(0, prev - 1))
      } else {
        const unreadRes = await notificationApi.getUnreadCount()
        if (unreadEpochRef.current === epoch) {
          setUnreadCount(Math.max(0, unreadRes.unreadCount))
        }
      }
      return updated
    } catch (error) {
      const message = formatApiError(error, 'Failed to mark notification as read.')
      setActionError(message)
      throw error
    } finally {
      setIsMutating(false)
    }
  }, [])

  const markAllAsRead = useCallback(async () => {
    setIsMutating(true)
    setActionError(null)
    try {
      const result = await notificationApi.markAllAsRead()
      const epoch = ++unreadEpochRef.current
      const readAtUtc = new Date().toISOString()

      for (const [key, entry] of wsRecordsByIdRef.current.entries()) {
        if (!entry.record.isRead) {
          wsRecordsByIdRef.current.set(key, {
            record: { ...entry.record, isRead: true, readAtUtc },
            epoch,
          })
        }
      }

      setItems((prev) => {
        if (readFilterRef.current === 'unread') {
          return []
        }
        return prev.map((item) =>
          item.isRead ? item : { ...item, isRead: true, readAtUtc },
        )
      })
      setRecentItems((prev) =>
        prev.map((item) =>
          item.isRead ? item : { ...item, isRead: true, readAtUtc },
        ),
      )
      setUnreadCount(0)
      return result.markedCount
    } catch (error) {
      const message = formatApiError(error, 'Failed to mark all notifications as read.')
      setActionError(message)
      throw error
    } finally {
      setIsMutating(false)
    }
  }, [])

  const deleteNotification = useCallback(async (externalUuid: string) => {
    setIsMutating(true)
    setActionError(null)
    try {
      const existingItem =
        itemsRef.current.find((i) => i.externalUuid === externalUuid) ??
        wsRecordsByIdRef.current.get(externalUuid)?.record
      const wasUnread = existingItem ? !existingItem.isRead : false

      await notificationApi.softDelete(externalUuid)
      ++unreadEpochRef.current
      deletedNotificationIdsRef.current.add(externalUuid)
      wsRecordsByIdRef.current.delete(externalUuid)

      setItems((prev) => prev.filter((item) => item.externalUuid !== externalUuid))
      setRecentItems((prev) =>
        prev.filter((item) => item.externalUuid !== externalUuid),
      )
      setTotalElements((prev) => (prev === null ? null : Math.max(0, prev - 1)))

      if (wasUnread) {
        setUnreadCount((prev) => Math.max(0, prev - 1))
      }
    } catch (error) {
      const message = formatApiError(error, 'Failed to delete notification.')
      setActionError(message)
      throw error
    } finally {
      setIsMutating(false)
    }
  }, [])

  const updatePreference = useCallback(
    async (
      eventSource: string,
      payload: UpdateNotificationPreferenceRequest,
    ) => {
      setIsMutating(true)
      setActionError(null)
      try {
        const updated = await notificationApi.upsertPreference(eventSource, payload)
        setPreferences((prev) =>
          mergePreferencesWithCanonical(
            prev.some((p) => p.eventSource === updated.eventSource)
              ? prev.map((p) => (p.eventSource === updated.eventSource ? updated : p))
              : [...prev, updated],
          ),
        )
        return updated
      } catch (error) {
        const message = formatApiError(
          error,
          'Failed to save notification preference.',
        )
        setActionError(message)
        throw error
      } finally {
        setIsMutating(false)
      }
    },
    [],
  )

  const reconnectWebSocket = useCallback(() => {
    wsClientRef.current?.connect()
  }, [])

  const clearActionError = useCallback(() => {
    setActionError(null)
  }, [])

  const value = useMemo<NotificationsContextValue>(
    () => ({
      items,
      recentItems,
      unreadCount,
      page,
      size,
      hasNext,
      totalElements,
      totalPages,
      pendingLiveWhilePaginated,
      readFilter,
      categoryFilter,
      isLoadingFeed,
      isLoadingPreferences,
      isMutating,
      feedError,
      preferencesError,
      actionError,
      wsStatus,
      wsStatusDetail,
      preferences,
      canReadNotifications,
      canManageNotifications,
      setPage,
      setPageSize,
      setReadFilter,
      setCategoryFilter,
      refreshFeedAndUnreadCount,
      fetchNotificationDetail,
      markAsRead,
      markAllAsRead,
      deleteNotification,
      loadPreferences,
      updatePreference,
      reconnectWebSocket,
      clearActionError,
    }),
    [
      items,
      recentItems,
      unreadCount,
      page,
      size,
      hasNext,
      totalElements,
      totalPages,
      pendingLiveWhilePaginated,
      readFilter,
      categoryFilter,
      isLoadingFeed,
      isLoadingPreferences,
      isMutating,
      feedError,
      preferencesError,
      actionError,
      wsStatus,
      wsStatusDetail,
      preferences,
      canReadNotifications,
      canManageNotifications,
      setPage,
      setPageSize,
      setReadFilter,
      setCategoryFilter,
      refreshFeedAndUnreadCount,
      fetchNotificationDetail,
      markAsRead,
      markAllAsRead,
      deleteNotification,
      loadPreferences,
      updatePreference,
      reconnectWebSocket,
      clearActionError,
    ],
  )

  return (
    <NotificationsContext.Provider value={value}>
      {children}
    </NotificationsContext.Provider>
  )
}
