package com.sportsvenue.user.role.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;

@Getter
@Setter
@NoArgsConstructor
@TableName("role")
public class RoleEntity {

    @TableId(value = "role_id", type= IdType.ASSIGN_ID)
    private Long roleId;

    private String roleCode;
    private String roleName;
    private String roleStatus;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
    private Long version;
}
