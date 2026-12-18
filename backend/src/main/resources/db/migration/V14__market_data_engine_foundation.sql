-- V14: Phase 16.4.3.2 Market Data Engine Foundation (Read-Only Delta Exchange India Registry & Stream State)
-- Strictly additive migration preserving V1-V13 and keeping DELTA_INDIA execution inactive.

ALTER TABLE exchange_contract_specs
    ADD COLUMN exchange_product_id BIGINT UNSIGNED NULL AFTER exchange_symbol,
    ADD COLUMN product_state VARCHAR(32) NULL AFTER spec_verified,
    ADD COLUMN trading_status VARCHAR(32) NULL AFTER product_state,
    ADD COLUMN last_synced_at_utc DATETIME(6) NULL AFTER updated_at_utc,
    ADD CONSTRAINT uq_ecs_exch_prod_eff UNIQUE (exchange_id, exchange_product_id, effective_from_utc),
    ADD KEY idx_ecs_exch_prod_active (exchange_id, exchange_product_id, effective_to_utc);

CREATE TABLE market_data_stream_state (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    external_uuid BINARY(16) NOT NULL,
    exchange_id BIGINT UNSIGNED NOT NULL,
    instrument_id BIGINT UNSIGNED NOT NULL,
    channel_type ENUM('REST','WEBSOCKET_PUBLIC') NOT NULL,
    timeframe_code VARCHAR(16) NOT NULL DEFAULT 'ALL',
    stream_status ENUM('DISCONNECTED','CONNECTING','CONNECTED','STALE','DEGRADED','RATE_LIMITED') NOT NULL,
    last_exchange_event_utc DATETIME(6) NULL,
    last_ingested_utc DATETIME(6) NULL,
    last_closed_candle_utc DATETIME(6) NULL,
    latest_price DECIMAL(24,8) NULL,
    latest_mark_price DECIMAL(24,8) NULL,
    change_24h_pct DECIMAL(10,4) NULL,
    consecutive_failures INT NOT NULL DEFAULT 0,
    last_error_detail VARCHAR(255) NULL,
    created_at_utc DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at_utc DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    CONSTRAINT uq_mdss_external_uuid UNIQUE (external_uuid),
    CONSTRAINT fk_mdss_exchange FOREIGN KEY (exchange_id) REFERENCES exchanges (id) ON DELETE RESTRICT,
    CONSTRAINT fk_mdss_instrument FOREIGN KEY (instrument_id) REFERENCES instruments (id) ON DELETE RESTRICT,
    CONSTRAINT uq_mdss_scope UNIQUE (exchange_id, instrument_id, channel_type, timeframe_code),
    CONSTRAINT chk_mdss_timeframe_code CHECK (timeframe_code IN ('ALL','1m','5m','15m','30m','1h','4h','1d')),
    CONSTRAINT chk_mdss_failures CHECK (consecutive_failures >= 0),
    CONSTRAINT chk_mdss_prices CHECK (
        (latest_price IS NULL OR latest_price > 0)
        AND (latest_mark_price IS NULL OR latest_mark_price > 0)
    ),
    KEY idx_mdss_status (stream_status, updated_at_utc DESC)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

-- 1. Seed Delta Exchange India as exchange registry entry (execution remains disabled: is_active = FALSE)
INSERT INTO exchanges (external_uuid, exchange_code, display_name, rest_base_url, ws_base_url, is_active)
VALUES (
    UUID_TO_BIN('01938900-0000-7000-8000-000000000001'),
    'DELTA_INDIA',
    'Delta Exchange India',
    'https://api.india.delta.exchange',
    'wss://public-socket.india.delta.exchange',
    FALSE
)
ON DUPLICATE KEY UPDATE
    display_name = VALUES(display_name),
    rest_base_url = VALUES(rest_base_url),
    ws_base_url = VALUES(ws_base_url);

-- 2. Seed strictly supported instruments ONLY: BTC, ETH, PAXG
INSERT INTO instruments (external_uuid, symbol, asset_name, asset_class, is_supported)
VALUES
    (UUID_TO_BIN('01938900-0001-7000-8000-000000000001'), 'BTC', 'Bitcoin', 'CRYPTO', TRUE),
    (UUID_TO_BIN('01938900-0001-7000-8000-000000000002'), 'ETH', 'Ethereum', 'CRYPTO', TRUE),
    (UUID_TO_BIN('01938900-0001-7000-8000-000000000003'), 'PAXG', 'PAX Gold', 'COMMODITY_TOKEN', TRUE)
ON DUPLICATE KEY UPDATE
    asset_name = VALUES(asset_name),
    asset_class = VALUES(asset_class),
    is_supported = VALUES(is_supported);

-- 3. Seed Delta Exchange India public REST market data source
INSERT INTO market_data_sources (external_uuid, source_code, source_type, priority, is_active)
VALUES (
    UUID_TO_BIN('01938900-0002-7000-8000-000000000001'),
    'DELTA_INDIA_REST',
    'EXCHANGE_REST',
    1,
    TRUE
)
ON DUPLICATE KEY UPDATE
    source_type = VALUES(source_type),
    priority = VALUES(priority),
    is_active = VALUES(is_active);

-- 4. Seed Delta India perpetual contract specs for BTCUSD (27), ETHUSD (3136), PAXGUSD (123006)
--    Kept spec_verified = FALSE until live /v2/products synchronization verifies operational metadata.
INSERT INTO exchange_contract_specs (
    external_uuid,
    exchange_id,
    instrument_id,
    exchange_symbol,
    exchange_product_id,
    contract_type,
    pnl_formula_code,
    base_currency,
    quote_currency,
    price_denomination,
    settlement_currency,
    fee_denomination,
    funding_denomination,
    contract_multiplier,
    tick_size,
    lot_size,
    min_order_qty,
    initial_margin_rate,
    maintenance_margin_rate,
    max_exchange_leverage,
    supported_order_types_json,
    supports_conditional_stop,
    supports_reduce_only,
    spec_verified,
    effective_from_utc
)
SELECT
    UUID_TO_BIN('01938900-0003-7000-8000-000000000001'),
    e.id,
    i.id,
    'BTCUSD',
    27,
    'LINEAR',
    'STANDARD',
    'BTC',
    'USD',
    'USD',
    'USD',
    'USD',
    'USD',
    0.001000000000,
    0.50000000,
    1.000000000000,
    1.000000000000,
    0.005000,
    0.002500,
    200.0000,
    '["MARKET","LIMIT"]',
    TRUE,
    TRUE,
    FALSE,
    '2026-01-01 00:00:00.000000'
FROM exchanges e
CROSS JOIN instruments i
WHERE e.exchange_code = 'DELTA_INDIA' AND i.symbol = 'BTC'
ON DUPLICATE KEY UPDATE
    exchange_product_id = VALUES(exchange_product_id),
    base_currency = VALUES(base_currency),
    quote_currency = VALUES(quote_currency),
    price_denomination = VALUES(price_denomination),
    settlement_currency = VALUES(settlement_currency);

INSERT INTO exchange_contract_specs (
    external_uuid,
    exchange_id,
    instrument_id,
    exchange_symbol,
    exchange_product_id,
    contract_type,
    pnl_formula_code,
    base_currency,
    quote_currency,
    price_denomination,
    settlement_currency,
    fee_denomination,
    funding_denomination,
    contract_multiplier,
    tick_size,
    lot_size,
    min_order_qty,
    initial_margin_rate,
    maintenance_margin_rate,
    max_exchange_leverage,
    supported_order_types_json,
    supports_conditional_stop,
    supports_reduce_only,
    spec_verified,
    effective_from_utc
)
SELECT
    UUID_TO_BIN('01938900-0003-7000-8000-000000000002'),
    e.id,
    i.id,
    'ETHUSD',
    3136,
    'LINEAR',
    'STANDARD',
    'ETH',
    'USD',
    'USD',
    'USD',
    'USD',
    'USD',
    0.010000000000,
    0.05000000,
    1.000000000000,
    1.000000000000,
    0.005000,
    0.002500,
    200.0000,
    '["MARKET","LIMIT"]',
    TRUE,
    TRUE,
    FALSE,
    '2026-01-01 00:00:00.000000'
FROM exchanges e
CROSS JOIN instruments i
WHERE e.exchange_code = 'DELTA_INDIA' AND i.symbol = 'ETH'
ON DUPLICATE KEY UPDATE
    exchange_product_id = VALUES(exchange_product_id),
    base_currency = VALUES(base_currency),
    quote_currency = VALUES(quote_currency),
    price_denomination = VALUES(price_denomination),
    settlement_currency = VALUES(settlement_currency);

INSERT INTO exchange_contract_specs (
    external_uuid,
    exchange_id,
    instrument_id,
    exchange_symbol,
    exchange_product_id,
    contract_type,
    pnl_formula_code,
    base_currency,
    quote_currency,
    price_denomination,
    settlement_currency,
    fee_denomination,
    funding_denomination,
    contract_multiplier,
    tick_size,
    lot_size,
    min_order_qty,
    initial_margin_rate,
    maintenance_margin_rate,
    max_exchange_leverage,
    supported_order_types_json,
    supports_conditional_stop,
    supports_reduce_only,
    spec_verified,
    effective_from_utc
)
SELECT
    UUID_TO_BIN('01938900-0003-7000-8000-000000000003'),
    e.id,
    i.id,
    'PAXGUSD',
    123006,
    'LINEAR',
    'STANDARD',
    'PAXG',
    'USD',
    'USD',
    'USD',
    'USD',
    'USD',
    0.001000000000,
    0.01000000,
    1.000000000000,
    1.000000000000,
    0.010000,
    0.005000,
    100.0000,
    '["MARKET","LIMIT"]',
    TRUE,
    TRUE,
    FALSE,
    '2026-01-01 00:00:00.000000'
FROM exchanges e
CROSS JOIN instruments i
WHERE e.exchange_code = 'DELTA_INDIA' AND i.symbol = 'PAXG'
ON DUPLICATE KEY UPDATE
    exchange_product_id = VALUES(exchange_product_id),
    base_currency = VALUES(base_currency),
    quote_currency = VALUES(quote_currency),
    price_denomination = VALUES(price_denomination),
    settlement_currency = VALUES(settlement_currency);

-- 5. Seed display metadata for supported instruments
INSERT INTO instrument_metadata (
    instrument_id,
    pair_display,
    correlation_group,
    chart_hex_color,
    price_display_decimals,
    qty_display_decimals
)
SELECT i.id, 'BTC/USD', 'CRYPTO_MAJOR', '#F7931A', 1, 3
FROM instruments i WHERE i.symbol = 'BTC'
ON DUPLICATE KEY UPDATE pair_display = VALUES(pair_display);

INSERT INTO instrument_metadata (
    instrument_id,
    pair_display,
    correlation_group,
    chart_hex_color,
    price_display_decimals,
    qty_display_decimals
)
SELECT i.id, 'ETH/USD', 'CRYPTO_MAJOR', '#627EEA', 2, 2
FROM instruments i WHERE i.symbol = 'ETH'
ON DUPLICATE KEY UPDATE pair_display = VALUES(pair_display);

INSERT INTO instrument_metadata (
    instrument_id,
    pair_display,
    correlation_group,
    chart_hex_color,
    price_display_decimals,
    qty_display_decimals
)
SELECT i.id, 'PAXG/USD', 'PRECIOUS_METALS', '#E5B842', 2, 3
FROM instruments i WHERE i.symbol = 'PAXG'
ON DUPLICATE KEY UPDATE pair_display = VALUES(pair_display);

-- 6. Seed initial REST stream-state baseline (DISCONNECTED until enabled & synced)
INSERT IGNORE INTO market_data_stream_state (
    external_uuid,
    exchange_id,
    instrument_id,
    channel_type,
    timeframe_code,
    stream_status,
    consecutive_failures
)
SELECT
    UUID_TO_BIN(CASE i.symbol
        WHEN 'BTC' THEN '01938900-0005-7000-8000-000000000001'
        WHEN 'ETH' THEN '01938900-0005-7000-8000-000000000002'
        ELSE '01938900-0005-7000-8000-000000000003'
    END),
    e.id,
    i.id,
    'REST',
    'ALL',
    'DISCONNECTED',
    0
FROM exchanges e
CROSS JOIN instruments i
WHERE e.exchange_code = 'DELTA_INDIA'
  AND i.symbol IN ('BTC', 'ETH', 'PAXG');

-- 7. Additive RBAC permissions extending V12 (MARKET_DATA_READ & MARKET_DATA_MANAGE)
INSERT INTO permissions (external_uuid, perm_code, category, description)
VALUES
    (UUID_TO_BIN('01938800-0001-7000-8000-000000000027'), 'MARKET_DATA_READ', 'MARKET_DATA', 'Read-only access to market data status, supported instruments, tickers, and historical candles.'),
    (UUID_TO_BIN('01938800-0001-7000-8000-000000000028'), 'MARKET_DATA_MANAGE', 'MARKET_DATA', 'Trigger read-only market data instrument synchronization and market-data maintenance operations.')
ON DUPLICATE KEY UPDATE
    category = VALUES(category),
    description = VALUES(description);

INSERT IGNORE INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id
FROM roles r
JOIN permissions p ON p.perm_code = 'MARKET_DATA_READ'
WHERE r.role_code IN ('VIEWER', 'OPERATOR', 'RISK_OFFICER', 'ADMIN');

INSERT IGNORE INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id
FROM roles r
JOIN permissions p ON p.perm_code = 'MARKET_DATA_MANAGE'
WHERE r.role_code IN ('OPERATOR', 'ADMIN');
