package com.algoforge.web.marketdata;

import com.algoforge.common.api.ApiResponse;
import com.algoforge.service.marketdata.MarketDataInstrumentRegistryService;
import com.algoforge.service.marketdata.MarketDataQueryService;
import com.algoforge.service.marketdata.delta.DeltaIndiaPublicRestClient;
import com.algoforge.service.marketdata.dto.MarketDataDtos.MarketCandleResponse;
import com.algoforge.service.marketdata.dto.MarketDataDtos.MarketDataStatusResponse;
import com.algoforge.service.marketdata.dto.MarketDataDtos.MarketDataSyncResponse;
import com.algoforge.service.marketdata.dto.MarketDataDtos.MarketInstrumentResponse;
import com.algoforge.service.marketdata.dto.MarketDataDtos.MarketTickerResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Authenticated, read-only REST API for Delta Exchange India market-data status, approved
 * instrument registry ({@code BTC}, {@code ETH}, {@code PAXG}), live public tickers, bounded
 * historical candles, and manual instrument metadata synchronization.
 */
@Validated
@RestController
@RequestMapping("/api/v1/market-data")
public class MarketDataController {

    private final MarketDataQueryService queryService;
    private final MarketDataInstrumentRegistryService registryService;

    public MarketDataController(
        MarketDataQueryService queryService,
        MarketDataInstrumentRegistryService registryService
    ) {
        this.queryService = queryService;
        this.registryService = registryService;
    }

    @GetMapping("/status")
    @PreAuthorize("hasAuthority('MARKET_DATA_READ')")
    public ResponseEntity<ApiResponse<MarketDataStatusResponse>> getStatus(HttpServletRequest httpRequest) {
        return ResponseEntity.ok(ApiResponse.ok(
            queryService.getMarketDataStatus(),
            httpRequest.getHeader("X-Correlation-Id")
        ));
    }

    @GetMapping("/instruments")
    @PreAuthorize("hasAuthority('MARKET_DATA_READ')")
    public ResponseEntity<ApiResponse<List<MarketInstrumentResponse>>> getInstruments(
        HttpServletRequest httpRequest
    ) {
        return ResponseEntity.ok(ApiResponse.ok(
            queryService.getSupportedInstruments(),
            httpRequest.getHeader("X-Correlation-Id")
        ));
    }

    @GetMapping("/instruments/{symbol}")
    @PreAuthorize("hasAuthority('MARKET_DATA_READ')")
    public ResponseEntity<ApiResponse<MarketInstrumentResponse>> getInstrument(
        @PathVariable @NotBlank @Size(max = 16) @Pattern(regexp = "^[A-Za-z0-9_-]{1,16}$") String symbol,
        HttpServletRequest httpRequest
    ) {
        return ResponseEntity.ok(ApiResponse.ok(
            queryService.getSupportedInstrument(symbol),
            httpRequest.getHeader("X-Correlation-Id")
        ));
    }

    @GetMapping("/tickers")
    @PreAuthorize("hasAuthority('MARKET_DATA_READ')")
    public ResponseEntity<ApiResponse<List<MarketTickerResponse>>> getTickers(HttpServletRequest httpRequest) {
        return ResponseEntity.ok(ApiResponse.ok(
            queryService.getAllLatestTickers(),
            httpRequest.getHeader("X-Correlation-Id")
        ));
    }

    @GetMapping("/tickers/{symbol}")
    @PreAuthorize("hasAuthority('MARKET_DATA_READ')")
    public ResponseEntity<ApiResponse<MarketTickerResponse>> getTicker(
        @PathVariable @NotBlank @Size(max = 16) @Pattern(regexp = "^[A-Za-z0-9_-]{1,16}$") String symbol,
        HttpServletRequest httpRequest
    ) {
        return ResponseEntity.ok(ApiResponse.ok(
            queryService.getLiveTicker(symbol),
            httpRequest.getHeader("X-Correlation-Id")
        ));
    }

    @GetMapping("/candles")
    @PreAuthorize("hasAuthority('MARKET_DATA_READ')")
    public ResponseEntity<ApiResponse<List<MarketCandleResponse>>> getCandles(
        @RequestParam @NotBlank @Size(max = 16) @Pattern(regexp = "^[A-Za-z0-9_-]{1,16}$") String symbol,
        @RequestParam(defaultValue = "1h") @NotBlank @Size(max = 8) String timeframe,
        @RequestParam(required = false) Instant fromUtc,
        @RequestParam(required = false) Instant toUtc,
        @RequestParam(defaultValue = "200") @Min(1) @Max(DeltaIndiaPublicRestClient.MAX_CANDLES_PER_REST_CALL) int limit,
        HttpServletRequest httpRequest
    ) {
        return ResponseEntity.ok(ApiResponse.ok(
            queryService.getCandles(symbol, timeframe, fromUtc, toUtc, limit),
            httpRequest.getHeader("X-Correlation-Id")
        ));
    }

    @PostMapping("/instruments/sync")
    @PreAuthorize("hasAuthority('MARKET_DATA_MANAGE')")
    public ResponseEntity<ApiResponse<MarketDataSyncResponse>> syncInstruments(HttpServletRequest httpRequest) {
        return ResponseEntity.ok(ApiResponse.ok(
            registryService.syncAllInstruments(),
            httpRequest.getHeader("X-Correlation-Id")
        ));
    }
}
