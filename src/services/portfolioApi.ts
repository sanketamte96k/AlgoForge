import type { PagedData } from '../types/api'
import type {
  AccountScope,
  AssetAllocationResponse,
  DailyPnlResponse,
  PortfolioBalanceSummaryResponse,
  PortfolioExposureSummaryResponse,
  PortfolioPositionSummaryResponse,
  PortfolioResponse,
  PortfolioTransactionResponse,
} from '../types/backendDomain'
import { apiRequest } from './apiClient'

export const STANDARD_PAPER_INITIAL_CAPITAL_INR = '10000.00'

export const portfolioApi = {
  listPortfolios(
    params: { scope?: AccountScope; page?: number; size?: number } = {},
    signal?: AbortSignal,
  ): Promise<PagedData<PortfolioResponse>> {
    return apiRequest<PagedData<PortfolioResponse>>('/api/v1/portfolios', {
      method: 'GET',
      signal,
      query: {
        scope: params.scope,
        page: params.page ?? 0,
        size: params.size ?? 20,
      },
    })
  },

  createPortfolio(payload: {
    accountScope: AccountScope
    portfolioName: string
    reportingCurrency: string
    exchangeAccountUuid?: string | null
  }): Promise<PortfolioResponse> {
    return apiRequest<PortfolioResponse>('/api/v1/portfolios', {
      method: 'POST',
      body: payload,
    })
  },

  getBalanceSummary(
    portfolioUuid: string,
    currency?: string,
    signal?: AbortSignal,
  ): Promise<PortfolioBalanceSummaryResponse> {
    return apiRequest<PortfolioBalanceSummaryResponse>(
      `/api/v1/portfolios/${encodeURIComponent(portfolioUuid)}/balance`,
      {
        method: 'GET',
        signal,
        query: { currency },
      },
    )
  },

  listTransactions(
    portfolioUuid: string,
    params: { currency?: string; page?: number; size?: number } = {},
    signal?: AbortSignal,
  ): Promise<PagedData<PortfolioTransactionResponse>> {
    return apiRequest<PagedData<PortfolioTransactionResponse>>(
      `/api/v1/portfolios/${encodeURIComponent(portfolioUuid)}/transactions`,
      {
        method: 'GET',
        signal,
        query: {
          currency: params.currency,
          page: params.page ?? 0,
          size: params.size ?? 50,
        },
      },
    )
  },

  postTransaction(
    portfolioUuid: string,
    payload: {
      expectedScope: AccountScope
      idempotencyKey: string
      entryType: 'DEPOSIT' | 'WITHDRAWAL' | 'REALIZED_GROSS_PNL' | 'FEE' | 'FUNDING' | 'MARGIN_LOCK' | 'MARGIN_RELEASE'
      settlementCurrency: string
      signedAmountSettlement: string | number
      marginDeltaSettlement?: string | number
    },
  ): Promise<PortfolioTransactionResponse> {
    return apiRequest<PortfolioTransactionResponse>(
      `/api/v1/portfolios/${encodeURIComponent(portfolioUuid)}/transactions`,
      {
        method: 'POST',
        body: payload,
      },
    )
  },

  listAllocations(
    portfolioUuid: string,
    params: { page?: number; size?: number } = {},
    signal?: AbortSignal,
  ): Promise<PagedData<AssetAllocationResponse>> {
    return apiRequest<PagedData<AssetAllocationResponse>>(
      `/api/v1/portfolios/${encodeURIComponent(portfolioUuid)}/allocations`,
      {
        method: 'GET',
        signal,
        query: {
          page: params.page ?? 0,
          size: params.size ?? 20,
        },
      },
    )
  },

  listPositions(
    portfolioUuid: string,
    params: {
      expectedScope?: AccountScope
      openOnly?: boolean
      page?: number
      size?: number
    } = {},
    signal?: AbortSignal,
  ): Promise<PagedData<PortfolioPositionSummaryResponse>> {
    return apiRequest<PagedData<PortfolioPositionSummaryResponse>>(
      `/api/v1/portfolios/${encodeURIComponent(portfolioUuid)}/positions`,
      {
        method: 'GET',
        signal,
        query: {
          expectedScope: params.expectedScope,
          openOnly: params.openOnly ?? false,
          page: params.page ?? 0,
          size: params.size ?? 50,
        },
      },
    )
  },

  getExposureSummary(
    portfolioUuid: string,
    expectedScope?: AccountScope,
    signal?: AbortSignal,
  ): Promise<PortfolioExposureSummaryResponse> {
    return apiRequest<PortfolioExposureSummaryResponse>(
      `/api/v1/portfolios/${encodeURIComponent(portfolioUuid)}/exposure`,
      {
        method: 'GET',
        signal,
        query: { expectedScope },
      },
    )
  },

  getDailyPnl(
    portfolioUuid: string,
    istDate: string,
    currency?: string,
    signal?: AbortSignal,
  ): Promise<DailyPnlResponse> {
    return apiRequest<DailyPnlResponse>(
      `/api/v1/portfolios/${encodeURIComponent(portfolioUuid)}/pnl/daily`,
      {
        method: 'GET',
        signal,
        query: { istDate, currency },
      },
    )
  },

  /**
   * Explicitly initializes the user's standard virtual INR 10,000.00 paper portfolio
   * using idempotent backend ledger transactions. Never call automatically on mount.
   */
  async initializeStandardPaperPortfolio(): Promise<{
    portfolio: PortfolioResponse
    balance: PortfolioBalanceSummaryResponse
  }> {
    const existing = await this.listPortfolios({ scope: 'PAPER', page: 0, size: 10 })
    const portfolio =
      existing.items.find((p) => p.active) ??
      existing.items[0] ??
      (await this.createPortfolio({
        accountScope: 'PAPER',
        portfolioName: 'Primary Paper Portfolio (INR)',
        reportingCurrency: 'INR',
      }))

    const txPage = await this.listTransactions(portfolio.externalUuid, {
      currency: 'INR',
      page: 0,
      size: 20,
    })

    const hasDepositOrSeed = txPage.items.some((tx) => tx.entryType === 'DEPOSIT')
    if (!hasDepositOrSeed) {
      await this.postTransaction(portfolio.externalUuid, {
        expectedScope: 'PAPER',
        idempotencyKey: `paper-init-inr-10000:${portfolio.externalUuid}`,
        entryType: 'DEPOSIT',
        settlementCurrency: 'INR',
        signedAmountSettlement: STANDARD_PAPER_INITIAL_CAPITAL_INR,
      })
    }

    const balance = await this.getBalanceSummary(portfolio.externalUuid, 'INR')
    return { portfolio, balance }
  },
}
