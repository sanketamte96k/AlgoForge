package com.algoforge.enums;

/**
 * Account lifecycle statuses matching {@code users.account_status} ENUM in V1.
 */
public enum AccountStatus {
    ACTIVE,
    LOCKED,
    DISABLED,
    PENDING_2FA
}
