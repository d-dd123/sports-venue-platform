package com.sportsvenue.user.account.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.sportsvenue.user.account.entity.UserAccountEntity;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

@Mapper
public interface UserAccountMapper extends BaseMapper<UserAccountEntity> {

    /**
     * 平台管理分页检索用户账号（不返回密码摘要）。
     */
    @Select("""
            <script>
            SELECT user_id, phone, nickname, account_status, token_version,
                   created_by_user_id, updated_by_user_id, created_at, updated_at, version
            FROM user_account
            WHERE 1 = 1
            <if test="phonePattern != null">
              AND phone LIKE #{phonePattern} ESCAPE '!'
            </if>
            <if test="nicknamePattern != null">
              AND nickname LIKE #{nicknamePattern} ESCAPE '!'
            </if>
            <if test="accountStatus != null">
              AND account_status = #{accountStatus}
            </if>
            ORDER BY created_at DESC, user_id DESC
            </script>
            """)
    Page<UserAccountEntity> selectAdminUsersPage(
            Page<UserAccountEntity> page,
            @Param("phonePattern") String phonePattern,
            @Param("nicknamePattern") String nicknamePattern,
            @Param("accountStatus") String accountStatus
    );
}
