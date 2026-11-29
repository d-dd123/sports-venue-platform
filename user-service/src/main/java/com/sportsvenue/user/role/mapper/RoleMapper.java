package com.sportsvenue.user.role.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.sportsvenue.user.role.entity.RoleEntity;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

@Mapper
public interface RoleMapper extends BaseMapper<RoleEntity> {

    /**
     * 加行锁查询生效角色字典记录，用于串行化平台管理员授权/撤销并发校验。
     */
    @Select("""
            SELECT role_id, role_code, role_name, role_status, created_at, updated_at, version
            FROM role
            WHERE role_code = #{roleCode}
              AND role_status = 'ACTIVE'
            FOR UPDATE
            """)
    RoleEntity selectActiveRoleForUpdate(@Param("roleCode") String roleCode);
}