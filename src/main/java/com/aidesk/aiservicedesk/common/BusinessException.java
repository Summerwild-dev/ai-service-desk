package com.aidesk.aiservicedesk.common;

/** 由业务层抛出，携带具体的错误信息。 */
public class BusinessException extends RuntimeException {
    public BusinessException(String message) {
        super(message);
    }
}
