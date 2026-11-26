package com.sportsvenue.user.membership.exception;

import com.sportsvenue.user.shared.exception.BusinessException;
import org.springframework.http.HttpStatus;

/**
 * 成员关系依赖存储不可用异常。
 */
public class MembershipStateUnavailableException extends BusinessException {

    public MembershipStateUnavailableException() {
        super(HttpStatus.SERVICE_UNAVAILABLE, "SERVICE_UNAVAILABLE", "成员授权服务暂不可用");
    }
}
