package com.sportsvenue.user.role.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.sportsvenue.user.role.dto.UserRoleCodeRow;
import com.sportsvenue.user.role.entity.UserRoleEntity;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

/**
 * 用户全局角色分配 Mapper（仅访问 user-service 本地 role / user_role 表）。
 */
@Mapper
public interface UserRoleMapper extends BaseMapper<UserRoleEntity> {

    /**
     * 查询指定用户当前生效的全部全局角色编码（分配状态与角色字典状态均须为 ACTIVE）。
     */
    @Select("""
            SELECT r.role_code
            FROM user_role ur
            INNER JOIN role r ON ur.role_id = r.role_id
            WHERE ur.user_id = #{userId}
              AND ur.assignment_status = 'ACTIVE'
              AND r.role_status = 'ACTIVE'
            ORDER BY r.role_code ASC
            """)
    List<String> findActiveRoleCodesByUserId(@Param("userId") Long userId);

    /**
     * 批量查询多个用户当前生效的全局角色编码（供平台分页列表批量装配）。
     */
    @Select("""
            <script>
            SELECT ur.user_id, r.role_code
            FROM user_role ur
            INNER JOIN role r ON ur.role_id = r.role_id
            WHERE ur.assignment_status = 'ACTIVE'
              AND r.role_status = 'ACTIVE'
              AND ur.user_id IN
              <foreach collection="userIds" item="userId" open="(" separator="," close=")">
                #{userId}
              </foreach>
            ORDER BY r.role_code ASC
            </script>
            """)
    List<UserRoleCodeRow> findActiveRoleCodesByUserIds(@Param("userIds") List<Long> userIds);

    /**
     * 统计当前拥有指定生效全局角色的用户数量（用于首次平台管理员初始化幂等判断）。
     */
    @Select("""
            SELECT COUNT(1)
            FROM user_role ur
            INNER JOIN role r ON ur.role_id = r.role_id
            WHERE r.role_code = #{roleCode}
              AND ur.assignment_status = 'ACTIVE'
              AND r.role_status = 'ACTIVE'
            """)
    long countActiveUsersByRoleCode(@Param("roleCode") String roleCode);

    /**
     * 统计除目标用户外，仍拥有指定生效角色且账号处于 ACTIVE 状态的用户数量（使用 FOR SHARE 当前读，配合角色行锁防止最后管理员保护 MVCC 竞态）。
     */
    @Select("""
            SELECT COUNT(1)
            FROM user_role ur
            INNER JOIN role r ON ur.role_id = r.role_id
            INNER JOIN user_account ua ON ur.user_id = ua.user_id
            WHERE r.role_code = #{roleCode}
              AND ur.assignment_status = 'ACTIVE'
              AND r.role_status = 'ACTIVE'
              AND ua.account_status = 'ACTIVE'
              AND ua.user_id <> #{excludeUserId}
            FOR SHARE
            """)
    long countOtherActiveAccountUsersWithActiveRole(
            @Param("roleCode") String roleCode,
            @Param("excludeUserId") Long excludeUserId
    );
}