package com.algoforge.service.identity;

import java.util.Set;

/**
 * Authoritative RBAC role and permission constants matching {@code V12__rbac_seed_catalogue.sql}.
 * Runtime authorization strictly loads granted roles and permissions from MySQL.
 */
public final class RbacConstants {

    public static final String ROLE_VIEWER = "VIEWER";
    public static final String ROLE_OPERATOR = "OPERATOR";
    public static final String ROLE_RISK_OFFICER = "RISK_OFFICER";
    public static final String ROLE_ADMIN = "ADMIN";

    public static final Set<String> APPROVED_ROLES = Set.of(
        ROLE_VIEWER,
        ROLE_OPERATOR,
        ROLE_RISK_OFFICER,
        ROLE_ADMIN
    );

    public static final Set<String> PRIVILEGED_ROLES = Set.of(
        ROLE_OPERATOR,
        ROLE_RISK_OFFICER,
        ROLE_ADMIN
    );

    public static final Set<String> ALLOWED_SELF_REGISTRATION_ROLES = Set.of(ROLE_VIEWER);

    public static final String PERM_PROFILE_READ = "PROFILE_READ";
    public static final String PERM_USER_READ = "USER_READ";
    public static final String PERM_USER_MANAGE = "USER_MANAGE";
    public static final String PERM_CREDENTIAL_MANAGE = "CREDENTIAL_MANAGE";
    public static final String PERM_STRATEGY_READ = "STRATEGY_READ";
    public static final String PERM_STRATEGY_WRITE = "STRATEGY_WRITE";
    public static final String PERM_STRATEGY_DEPLOY_PAPER = "STRATEGY_DEPLOY_PAPER";
    public static final String PERM_LIVE_APPROVE = "LIVE_APPROVE";
    public static final String PERM_RESEARCH_READ = "RESEARCH_READ";
    public static final String PERM_RESEARCH_EXECUTE = "RESEARCH_EXECUTE";
    public static final String PERM_PAPER_READ = "PAPER_READ";
    public static final String PERM_PAPER_TRADE_EXECUTE = "PAPER_TRADE_EXECUTE";
    public static final String PERM_PORTFOLIO_READ = "PORTFOLIO_READ";
    public static final String PERM_LEDGER_REVERSAL = "LEDGER_REVERSAL";
    public static final String PERM_EXECUTION_READ = "EXECUTION_READ";
    public static final String PERM_ORDER_MANUAL_EXIT = "ORDER_MANUAL_EXIT";
    public static final String PERM_LIVE_EXECUTION_CONTROL = "LIVE_EXECUTION_CONTROL";
    public static final String PERM_RISK_READ = "RISK_READ";
    public static final String PERM_RISK_EDIT = "RISK_EDIT";
    public static final String PERM_RISK_EVENT_ACKNOWLEDGE = "RISK_EVENT_ACKNOWLEDGE";
    public static final String PERM_KILL_SWITCH_TRIGGER = "KILL_SWITCH_TRIGGER";
    public static final String PERM_KILL_SWITCH_RESET = "KILL_SWITCH_RESET";
    public static final String PERM_NOTIFICATION_READ = "NOTIFICATION_READ";
    public static final String PERM_NOTIFICATION_MANAGE = "NOTIFICATION_MANAGE";
    public static final String PERM_AUDIT_READ = "AUDIT_READ";
    public static final String PERM_SYSTEM_MONITOR_READ = "SYSTEM_MONITOR_READ";
    public static final String PERM_MARKET_DATA_READ = "MARKET_DATA_READ";
    public static final String PERM_MARKET_DATA_MANAGE = "MARKET_DATA_MANAGE";
    public static final String PERM_STRATEGY_VALIDATION_REVIEW = "STRATEGY_VALIDATION_REVIEW";

    public static final Set<String> APPROVED_PERMISSIONS = Set.of(
        PERM_PROFILE_READ,
        PERM_USER_READ,
        PERM_USER_MANAGE,
        PERM_CREDENTIAL_MANAGE,
        PERM_STRATEGY_READ,
        PERM_STRATEGY_WRITE,
        PERM_STRATEGY_DEPLOY_PAPER,
        PERM_LIVE_APPROVE,
        PERM_RESEARCH_READ,
        PERM_RESEARCH_EXECUTE,
        PERM_PAPER_READ,
        PERM_PAPER_TRADE_EXECUTE,
        PERM_PORTFOLIO_READ,
        PERM_LEDGER_REVERSAL,
        PERM_EXECUTION_READ,
        PERM_ORDER_MANUAL_EXIT,
        PERM_LIVE_EXECUTION_CONTROL,
        PERM_RISK_READ,
        PERM_RISK_EDIT,
        PERM_RISK_EVENT_ACKNOWLEDGE,
        PERM_KILL_SWITCH_TRIGGER,
        PERM_KILL_SWITCH_RESET,
        PERM_NOTIFICATION_READ,
        PERM_NOTIFICATION_MANAGE,
        PERM_AUDIT_READ,
        PERM_SYSTEM_MONITOR_READ,
        PERM_MARKET_DATA_READ,
        PERM_MARKET_DATA_MANAGE,
        PERM_STRATEGY_VALIDATION_REVIEW
    );

    private RbacConstants() {
    }
}
