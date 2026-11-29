package com.sportsvenue.user.account.constant;

import java.util.Set;

/**
 * user_account.account_status 取值。
 */
public final class AccountStatus {

    public static final String ACTIVE = "ACTIVE";
    public static final String DISABLED = "DISABLED";
    public static final Set<String> ALL = Set.of(ACTIVE, DISABLED);

    private AccountStatus() {
    }
}
