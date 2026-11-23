package com.sportsvenue.user.account.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;

@Setter
@Getter
@NoArgsConstructor
@TableName("user_account")
public class UserAccountEntity {

    @TableId(value = "user_id", type = IdType.ASSIGN_ID)
    private Long userId;

    private String phone;
    private String passwordHash;
    private String nickname;
    private String accountStatus;
    private Long tokenVersion;
    private Long createdByUserId;
    private Long updatedByUserId;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
    private Long version;
}
