import { fireEvent, render, screen, waitFor } from '@testing-library/react'
import { MemoryRouter } from 'react-router-dom'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { DemoAuthContext, type DemoAuthContextValue } from '../../context/demoAuth'
import { ApiClientError } from '../../services/apiClient'
import { strategyApi } from '../../services/strategyApi'
import { strategyValidationApi } from '../../services/strategyValidationApi'
import { StrategiesPage } from '../StrategiesPage'

function renderStrategies(permissions: string[]) {
  const value: DemoAuthContextValue = {
    user: {
      externalUuid: 'u-p17-1',
      username: 'quant_op',
      email: 'quant@algoforge.local',
      displayName: 'Quant Operator',
      preferredTimezone: 'Asia/Kolkata',
      roles: ['OPERATOR'],
      permissions,
      accountStatus: 'ACTIVE',
      lastLoginAtUtc: '2026-12-19T06:00:00Z',
      createdAtUtc: '2026-12-01T00:00:00Z',
    },
    session: null,
    isAuthenticated: true,
    hasBackendSession: true,
    authMode: 'backend',
    lastClearReason: null,
    loginWithBackend: vi.fn() as unknown as DemoAuthContextValue['loginWithBackend'],
    completeDemoLogin: vi.fn(),
    logoutDemo: vi.fn(),
    logout: vi.fn(async () => {}),
    hasPermission: (p: string) => permissions.includes(p),
  }

  return render(
    <MemoryRouter>
      <DemoAuthContext.Provider value={value}>
        <StrategiesPage />
      </DemoAuthContext.Provider>
    </MemoryRouter>,
  )
}

describe('StrategiesPage Registry & Immutable Versioning (Phase 17.2)', () => {
  beforeEach(() => {
    vi.restoreAllMocks()
    vi.spyOn(strategyValidationApi, 'getStrategyStatus').mockRejectedValue(
      new ApiClientError({ message: 'Not found', status: 404, code: 'NOT_FOUND' }),
    )
  })

  it('renders empty state and API error state truthfully without mock strategies', async () => {
    const listSpy = vi
      .spyOn(strategyApi, 'listStrategies')
      .mockResolvedValueOnce({
        items: [],
        page: 0,
        size: 50,
        hasNext: false,
        totalElements: 0,
        totalPages: 0,
      })
      .mockRejectedValueOnce(new ApiClientError({ message: 'Registry unavailable', status: 503, code: 'UNAVAILABLE' }))
    vi.spyOn(strategyApi, 'listNativeIdentities').mockResolvedValue([])

    renderStrategies(['STRATEGY_READ'])

    await waitFor(() => {
      expect(screen.getByText('No Matching Strategies')).toBeInTheDocument()
    })
    expect(screen.queryByText(/BTC Trend/i)).not.toBeInTheDocument()

    fireEvent.click(screen.getByRole('button', { name: /Refresh/i }))
    await waitFor(() => {
      expect(screen.getByText('Registry unavailable')).toBeInTheDocument()
    })
    expect(listSpy).toHaveBeenCalledTimes(2)
  })

  it('renders native and UNVERIFIED external strategies, supports filtering, version history, and hash verification', async () => {
    const listSpy = vi.spyOn(strategyApi, 'listStrategies').mockResolvedValue({
      items: [
        {
          externalUuid: 's-nat-1',
          ownerUuid: 'u-p17-1',
          ownerUsername: 'quant_op',
          slug: 'native-trend-following',
          name: 'Trend Following',
          description: 'Logical native identity',
          strategyOrigin: 'NATIVE',
          strategyCategory: 'TREND_FOLLOWING',
          verificationStatus: 'UNVERIFIED',
          registryStage: 'REGISTERED',
          liveExecutionEnabled: false,
          currentVersionUuid: 'v-1',
          currentVersionSemver: '1.0.0',
          currentVersionLifecycleState: 'DEVELOPMENT',
          archived: false,
          archivedAtUtc: null,
          createdAtUtc: '2026-12-19T06:00:00Z',
          updatedAtUtc: '2026-12-19T06:00:00Z',
        },
        {
          externalUuid: 's-ext-1',
          ownerUuid: 'u-p17-1',
          ownerUsername: 'quant_op',
          slug: 'ext-xrp-momentum',
          name: 'External XRP Momentum',
          description: 'Imported external strategy',
          strategyOrigin: 'EXTERNAL_IMPORT',
          strategyCategory: 'MOMENTUM',
          verificationStatus: 'UNVERIFIED',
          registryStage: 'DRAFT',
          liveExecutionEnabled: false,
          proposedInstruments: ['XRPUSD'],
          unsupportedProposedInstruments: ['XRPUSD'],
          externalMetadata: {
            externalUuid: 'esm-1',
            providerName: 'VendorX',
            sourceUrlOrRepo: 'https://github.com/example/xrp',
            originalStrategyName: 'XRP Moon',
            originalVersion: '1.2',
            sourceProvenance: 'Public repo',
            rawSourceFormat: 'PSEUDOCODE',
            rawSourceCode: null,
            rawSourceSha256: null,
            claimedReturnPct: '185.0000',
            claimedProfitFactor: '2.9000',
            claimedMaxDrawdownPct: '4.1000',
            claimedWinRatePct: '65.0000',
            claimedTimeframe: '1h',
            claimedNotes: 'Claimed only',
            claimedMetadataJson: null,
            claimTrustLabel: 'UNVERIFIED',
            importedAtUtc: '2026-12-19T06:00:00Z',
            updatedAtUtc: '2026-12-19T06:00:00Z',
          },
          archived: false,
          archivedAtUtc: null,
          createdAtUtc: '2026-12-19T06:00:00Z',
          updatedAtUtc: '2026-12-19T06:00:00Z',
        },
      ],
      page: 0,
      size: 50,
      hasNext: false,
      totalElements: 2,
      totalPages: 1,
    })

    vi.spyOn(strategyApi, 'listNativeIdentities').mockResolvedValue([])
    vi.spyOn(strategyApi, 'listVersions').mockResolvedValue({
      items: [
        {
          externalUuid: 'v-1',
          strategyUuid: 's-nat-1',
          parentVersionUuid: null,
          createdByUsername: 'quant_op',
          versionSemver: '1.0.0',
          versionNumber: 1,
          specSha256: 'a'.repeat(64),
          dslSpecJson: '{"instruments":["BTCUSD"]}',
          lifecycleState: 'DEVELOPMENT',
          registryStage: 'REGISTERED',
          liveExecutionEnabled: false,
          immutable: true,
          lockedAtUtc: '2026-12-19T06:00:00Z',
          changeSummary: 'Initial locked version',
          parameters: [],
          createdAtUtc: '2026-12-19T06:00:00Z',
          updatedAtUtc: '2026-12-19T06:00:00Z',
        },
      ],
      page: 0,
      size: 20,
      hasNext: false,
      totalElements: 1,
      totalPages: 1,
    })
    vi.spyOn(strategyApi, 'listLifecycleEvents').mockResolvedValue({
      items: [],
      page: 0,
      size: 20,
      hasNext: false,
      totalElements: 0,
      totalPages: 0,
    })
    const verifySpy = vi.spyOn(strategyApi, 'verifyVersionHash').mockResolvedValue({
      strategyUuid: 's-nat-1',
      versionUuid: 'v-1',
      versionSemver: '1.0.0',
      hashVerified: true,
      storedSpecSha256: 'a'.repeat(64),
      recomputedSpecSha256: 'a'.repeat(64),
      immutable: true,
      verifiedAtUtc: '2026-12-19T06:05:00Z',
    })

    renderStrategies(['STRATEGY_READ', 'STRATEGY_WRITE'])

    await waitFor(() => {
      expect(screen.getByText('Trend Following')).toBeInTheDocument()
    })
    expect(screen.getByText('External XRP Momentum')).toBeInTheDocument()
    expect(screen.getAllByText('UNVERIFIED').length).toBeGreaterThanOrEqual(2)

    // Filter by origin passes parameter to backend API
    fireEvent.change(screen.getByLabelText('Filter by origin'), {
      target: { value: 'EXTERNAL_IMPORT' },
    })
    await waitFor(() => {
      expect(listSpy).toHaveBeenLastCalledWith(
        expect.objectContaining({ origin: 'EXTERNAL_IMPORT' }),
      )
    })

    // Expand External row -> displays UNVERIFIED provenance & XRPUSD research block warning
    fireEvent.click(screen.getByText('External XRP Momentum'))
    await waitFor(() => {
      expect(
        screen.getByText(/Blocked from research\/backtesting until instrument onboarding: XRPUSD/i),
      ).toBeInTheDocument()
      expect(screen.getByText(/External Provenance & Claimed Metrics \(UNVERIFIED\)/i)).toBeInTheDocument()
    })

    // Expand Native row -> loads version history and verifies SHA-256 hash
    fireEvent.click(screen.getByText('Trend Following'))
    await waitFor(() => {
      expect(screen.getByText('v1.0.0 (#1)')).toBeInTheDocument()
    })
    fireEvent.click(screen.getByRole('button', { name: /Verify Hash/i }))
    await waitFor(() => {
      expect(verifySpy).toHaveBeenCalledWith('s-nat-1', 'v-1')
      expect(screen.getByText('SHA-256 Verified')).toBeInTheDocument()
    })
  })
})
