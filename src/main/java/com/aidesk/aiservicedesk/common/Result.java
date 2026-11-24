package com.aidesk.aiservicedesk.common;

import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Getter;

/** 接口统一响应，业务结果码 1 表示成功，0 表示失败。 */
@Getter
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public final class Result<T> {
    private final int code;
    private final String message;
    private final T data;

    public static <T> Result<T> success(T data) {
        return new Result<>(1, "true", data);
    }

    public static Result<Void> success() {
        return success(null);
    }

    public static <T> Result<T> failure(String message) {
        return new Result<>(0, message, null);
    }
}
