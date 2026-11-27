package com.sportsvenue.venue.merchant.entity;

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
@TableName("merchant")
public class MerchantEntity {

    @TableId(value = "merchant_id", type = IdType.ASSIGN_ID)
    private Long merchantId;

    private Long applicantUserId;
    private String businessName;
    private String contactName;
    private String contactPhone;
    private String merchantStatus;
    private Long reviewedByUserId;
    private String reviewReason;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
    private Long version;
}
