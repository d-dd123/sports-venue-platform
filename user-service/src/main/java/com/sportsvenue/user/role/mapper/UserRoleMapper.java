package com.sportsvenue.user.role.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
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
}