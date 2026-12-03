-- =============================================================================
-- AlgoForge MySQL 8.0 Schema - Migration V12
-- Approved RBAC Role & Permission Seed Catalogue (Idempotent & Non-Destructive)
-- Preserves existing surrogate IDs, external UUIDs, custom records & user_roles.
-- =============================================================================

-- -----------------------------------------------------------------------------
-- 1. Four Approved System Roles
-- -----------------------------------------------------------------------------
INSERT INTO roles (external_uuid, role_code, role_name, description, is_system_role)
VALUES
    (UUID_TO_BIN('01938800-0000-7000-8000-000000000001'), 'VIEWER', 'Viewer', 'Read-only access to dashboard, portfolio, strategy specs, paper views, and research.', TRUE),
    (UUID_TO_BIN('01938800-0000-7000-8000-000000000002'), 'OPERATOR', 'Operator', 'Operational strategy authoring, research execution, paper trading, and emergency exit/halt.', TRUE),
    (UUID_TO_BIN('01938800-0000-7000-8000-000000000003'), 'RISK_OFFICER', 'Risk Officer', 'Risk configuration, alert acknowledgement, emergency halt governance, and audit oversight.', TRUE),
    (UUID_TO_BIN('01938800-0000-7000-8000-000000000004'), 'ADMIN', 'Administrator', 'Identity/RBAC governance, credentials, ledger reversals, manual live approval, and audit.', TRUE)
ON DUPLICATE KEY UPDATE
    role_name = VALUES(role_name),
    description = VALUES(description),
    is_system_role = VALUES(is_system_role);

-- -----------------------------------------------------------------------------
-- 2. Granular Platform Permission Catalogue (26 Stable Permissions)
-- -----------------------------------------------------------------------------
INSERT INTO permissions (external_uuid, perm_code, category, description)
VALUES
    (UUID_TO_BIN('01938800-0001-7000-8000-000000000001'), 'PROFILE_READ', 'IDENTITY', 'View authenticated user profile and active session metadata'),
    (UUID_TO_BIN('01938800-0001-7000-8000-000000000002'), 'USER_READ', 'IDENTITY', 'View platform user accounts, RBAC roles, and permission assignments'),
    (UUID_TO_BIN('01938800-0001-7000-8000-000000000003'), 'USER_MANAGE', 'IDENTITY', 'Assign/revoke roles and manage user account activation/lockout lifecycle'),
    (UUID_TO_BIN('01938800-0001-7000-8000-000000000004'), 'CREDENTIAL_MANAGE', 'IDENTITY', 'Manage encrypted exchange API credential metadata and key rotation'),
    (UUID_TO_BIN('01938800-0001-7000-8000-000000000005'), 'STRATEGY_READ', 'STRATEGY', 'View strategies, versions, parameters, indicators, and lifecycle history'),
    (UUID_TO_BIN('01938800-0001-7000-8000-000000000006'), 'STRATEGY_WRITE', 'STRATEGY', 'Create strategies, edit unlocked versions, and fork new strategy versions'),
    (UUID_TO_BIN('01938800-0001-7000-8000-000000000007'), 'STRATEGY_DEPLOY_PAPER', 'STRATEGY', 'Deploy validated strategy versions into paper trading mode'),
    (UUID_TO_BIN('01938800-0001-7000-8000-000000000008'), 'LIVE_APPROVE', 'STRATEGY', 'Provide manual two-person approval on PASS strategy versions before live deployment'),
    (UUID_TO_BIN('01938800-0001-7000-8000-000000000009'), 'RESEARCH_READ', 'RESEARCH', 'View historical candles, research experiments, backtest runs, and validation results'),
    (UUID_TO_BIN('01938800-0001-7000-8000-000000000010'), 'RESEARCH_EXECUTE', 'RESEARCH', 'Launch historical data sync jobs, experiments, backtests, walk-forward, and validation'),
    (UUID_TO_BIN('01938800-0001-7000-8000-000000000011'), 'PAPER_READ', 'PAPER', 'View paper trading sessions, orders, fills, positions, and paper daily P&L'),
    (UUID_TO_BIN('01938800-0001-7000-8000-000000000012'), 'PAPER_TRADE_EXECUTE', 'PAPER', 'Start/stop paper trading sessions and execute simulated paper orders'),
    (UUID_TO_BIN('01938800-0001-7000-8000-000000000013'), 'PORTFOLIO_READ', 'PORTFOLIO', 'View portfolios, balances, allocations, positions, and realized/daily P&L'),
    (UUID_TO_BIN('01938800-0001-7000-8000-000000000014'), 'LEDGER_REVERSAL', 'PORTFOLIO', 'Post compensating CORRECTION_REVERSAL entries to append-only financial ledgers'),
    (UUID_TO_BIN('01938800-0001-7000-8000-000000000015'), 'EXECUTION_READ', 'EXECUTION', 'View live trading sessions, orders, fills, reconciliations, and execution events'),
    (UUID_TO_BIN('01938800-0001-7000-8000-000000000016'), 'ORDER_MANUAL_EXIT', 'EXECUTION', 'Execute emergency manual exit/close controls on open positions or orders'),
    (UUID_TO_BIN('01938800-0001-7000-8000-000000000017'), 'LIVE_EXECUTION_CONTROL', 'EXECUTION', 'Start or control live exchange trading sessions (never assigned by default)'),
    (UUID_TO_BIN('01938800-0001-7000-8000-000000000018'), 'RISK_READ', 'RISK', 'View risk profiles, limits, margin/exposure snapshots, and risk violations'),
    (UUID_TO_BIN('01938800-0001-7000-8000-000000000019'), 'RISK_EDIT', 'RISK', 'Create or update versioned risk configurations within hard safety bounds'),
    (UUID_TO_BIN('01938800-0001-7000-8000-000000000020'), 'RISK_EVENT_ACKNOWLEDGE', 'RISK', 'Acknowledge resolved or reviewed risk events'),
    (UUID_TO_BIN('01938800-0001-7000-8000-000000000021'), 'KILL_SWITCH_TRIGGER', 'RISK', 'Trigger immediate manual emergency kill switch halt'),
    (UUID_TO_BIN('01938800-0001-7000-8000-000000000022'), 'KILL_SWITCH_RESET', 'RISK', 'Reset an active emergency kill switch after formal safety clearance'),
    (UUID_TO_BIN('01938800-0001-7000-8000-000000000023'), 'NOTIFICATION_READ', 'NOTIFICATION', 'View notifications, templates, preferences, and delivery attempts'),
    (UUID_TO_BIN('01938800-0001-7000-8000-000000000024'), 'NOTIFICATION_MANAGE', 'NOTIFICATION', 'Update user notification preferences and mark notifications read/archived'),
    (UUID_TO_BIN('01938800-0001-7000-8000-000000000025'), 'AUDIT_READ', 'AUDIT', 'Read append-only audit logs, security events, config changes, and deployment audits'),
    (UUID_TO_BIN('01938800-0001-7000-8000-000000000026'), 'SYSTEM_MONITOR_READ', 'AUDIT', 'View system health events, exchange connection events, and outbox status')
ON DUPLICATE KEY UPDATE
    category = VALUES(category),
    description = VALUES(description);

-- -----------------------------------------------------------------------------
-- 3. Least-Privilege Role -> Permission Mapping (Additive / Repeatable)
--    Notice LIVE_EXECUTION_CONTROL is intentionally unassigned by default.
-- -----------------------------------------------------------------------------
INSERT IGNORE INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id
  FROM roles r
  JOIN permissions p
 WHERE
    (
        r.role_code = 'VIEWER'
        AND p.perm_code IN (
            'PROFILE_READ',
            'STRATEGY_READ',
            'RESEARCH_READ',
            'PAPER_READ',
            'PORTFOLIO_READ',
            'NOTIFICATION_READ'
        )
    )
    OR (
        r.role_code = 'OPERATOR'
        AND p.perm_code IN (
            'PROFILE_READ',
            'STRATEGY_READ',
            'STRATEGY_WRITE',
            'STRATEGY_DEPLOY_PAPER',
            'RESEARCH_READ',
            'RESEARCH_EXECUTE',
            'PAPER_READ',
            'PAPER_TRADE_EXECUTE',
            'PORTFOLIO_READ',
            'EXECUTION_READ',
            'ORDER_MANUAL_EXIT',
            'RISK_READ',
            'RISK_EVENT_ACKNOWLEDGE',
            'KILL_SWITCH_TRIGGER',
            'NOTIFICATION_READ',
            'NOTIFICATION_MANAGE'
        )
    )
    OR (
        r.role_code = 'RISK_OFFICER'
        AND p.perm_code IN (
            'PROFILE_READ',
            'STRATEGY_READ',
            'RESEARCH_READ',
            'PORTFOLIO_READ',
            'EXECUTION_READ',
            'RISK_READ',
            'RISK_EDIT',
            'RISK_EVENT_ACKNOWLEDGE',
            'KILL_SWITCH_TRIGGER',
            'KILL_SWITCH_RESET',
            'NOTIFICATION_READ',
            'NOTIFICATION_MANAGE',
            'AUDIT_READ',
            'SYSTEM_MONITOR_READ'
        )
    )
    OR (
        r.role_code = 'ADMIN'
        AND p.perm_code IN (
            'PROFILE_READ',
            'USER_READ',
            'USER_MANAGE',
            'CREDENTIAL_MANAGE',
            'STRATEGY_READ',
            'LIVE_APPROVE',
            'RESEARCH_READ',
            'PORTFOLIO_READ',
            'EXECUTION_READ',
            'LEDGER_REVERSAL',
            'RISK_READ',
            'KILL_SWITCH_TRIGGER',
            'NOTIFICATION_READ',
            'NOTIFICATION_MANAGE',
            'AUDIT_READ',
            'SYSTEM_MONITOR_READ'
        )
    );
