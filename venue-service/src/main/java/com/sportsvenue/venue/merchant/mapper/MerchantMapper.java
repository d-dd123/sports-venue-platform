package com.sportsvenue.venue.merchant.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.sportsvenue.venue.merchant.entity.MerchantEntity;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

@Mapper
public interface MerchantMapper extends BaseMapper<MerchantEntity> {

    @Select("""
            SELECT merchant_id, applicant_user_id, business_name, contact_name, contact_phone,
                   merchant_status, reviewed_by_user_id, review_reason, created_at, updated_at, version
            FROM merchant
            WHERE merchant_id = #{merchantId}
            FOR UPDATE
            """)
    MerchantEntity selectByIdForUpdate(@Param("merchantId") Long merchantId);
}
