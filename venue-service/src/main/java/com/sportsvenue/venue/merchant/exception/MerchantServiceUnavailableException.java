package com.sportsvenue.venue.merchant.exception;

import com.sportsvenue.venue.shared.exception.BusinessException;
import org.springframework.http.HttpStatus;

/**
 * 商家业务依赖（数据库或 user-service 内部接口）暂不可用异常。
 */
public class MerchantServiceUnavailableException extends BusinessException {

    public MerchantServiceUnavailableException(String message) {
        super(HttpStatus.SERVICE_UNAVAILABLE, "SERVICE_UNAVAILABLE", message);
    }
}
