package com.sportsvenue.user.role.constant;

import java.util.Set;

/**
 * role.role_status 与 user_role.assignment_status 的生效取值。
 */
public final class RoleStatus {

    /** 角色字典项生效。 */
    public static final String ACTIVE = "ACTIVE";

    /** 用户角色分配生效。 */
    public static final String ASSIGNMENT_ACTIVE = "ACTIVE";

    /** 用户角色分配已撤销。 */
    public static final String ASSIGNMENT_REVOKED = "REVOKED";

    public static final Set<String> ASSIGNMENT_ALL = Set.of(ASSIGNMENT_ACTIVE, ASSIGNMENT_REVOKED);

    private RoleStatus() {
    }
}
