package com.sportsvenue.user.membership.entity;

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
@TableName("merchant_membership")
public class MerchantMembershipEntity {

    @TableId(value = "membership_id", type = IdType.ASSIGN_ID)
    private Long membershipId;

    private Long userId;
    private Long merchantId;
    private String status;
    private Long grantedByUserId;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
    private Long version;
}
