package com.aidesk.aiservicedesk.common;


import lombok.extern.slf4j.Slf4j;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@Slf4j
@RestControllerAdvice
public class WebExceptionAdvice {

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public Result<Void> handleInvalidBody() {
        return Result.failure("请提供有效的 JSON 请求体");
    }

    @ExceptionHandler(Exception.class)
    public Result<Void> handleUnexpectedException(Exception e) {
        log.error("请求处理异常", e);
        return Result.failure("服务器异常");
    }
}
