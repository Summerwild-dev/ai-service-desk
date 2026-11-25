package com.aidesk.aiservicedesk.common;


import lombok.extern.slf4j.Slf4j;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@Slf4j
@RestControllerAdvice
public class WebExceptionAdvice {

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public Result<Void> handleInvalidBody() {
        return Result.failure("请提供有效的 JSON 请求体");
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public Result<Void> handleInvalidArguments(MethodArgumentNotValidException ex) {
        var error = ex.getBindingResult().getFieldError();
        if (error == null) {
            var global = ex.getBindingResult().getGlobalError();
            return Result.failure(global != null ? global.getDefaultMessage() : "请求参数校验失败");
        }
        String reason = error.isBindingFailure() ? "格式不正确" : error.getDefaultMessage();
        return Result.failure("参数 " + error.getField() + "：" + reason);
    }

    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public Result<Void> handleTypeMismatch(MethodArgumentTypeMismatchException ex) {
        return Result.failure("参数 " + ex.getName() + " 格式不正确");
    }

    @ExceptionHandler(Exception.class)
    public Result<Void> handleUnexpectedException(Exception e) {
        log.error("请求处理异常", e);
        return Result.failure("服务器异常");
    }
}
