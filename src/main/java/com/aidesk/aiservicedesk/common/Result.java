package com.aidesk.aiservicedesk.common;

import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Getter;

/** 接口统一响应，code 为 200 表示成功。 */
@Getter
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public final class Result<T> {
    private final int code;
    private final String message;
    private final T data;

    public static <T> Result<T> success(T data) {
        return new Result<>(200, "成功", data);
    }

    public static Result<Void> success() {
        return success(null);
    }

    public static <T> Result<T> failure(int code, String message) {
        return new Result<>(code, message, null);
    }
}
