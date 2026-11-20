package com.sportsvenue.user.role.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;

@Getter
@Setter
@NoArgsConstructor
@TableName("user_role")
public class UserRoleEntity {

    private Long userId;
    private Long roleId;
    private Long grantedByUserId;
    private LocalDateTime grantedAt;
    private LocalDateTime revokedAt;
    private String assignmentStatus;
}
