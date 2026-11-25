package com.aidesk.aiservicedesk.interceptor;

import com.aidesk.aiservicedesk.common.BaseContext;
import com.aidesk.aiservicedesk.common.JwtUtil;
import io.jsonwebtoken.JwtException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.AsyncHandlerInterceptor;

@Component
public class JwtInterceptor implements AsyncHandlerInterceptor {
    private static final String BEARER_PREFIX = "Bearer ";

    @Autowired
    private JwtUtil jwtUtil;

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        BaseContext.removeCurrentId();
        String header = request.getHeader(HttpHeaders.AUTHORIZATION);
        if (header == null || !header.regionMatches(true, 0, BEARER_PREFIX, 0, BEARER_PREFIX.length())) {
            return true;
        }
        String token = header.substring(BEARER_PREFIX.length()).trim();
        try {
            var claims = jwtUtil.parseToken(token);
            BaseContext.setCurrentId(Long.valueOf(claims.getSubject()));
            BaseContext.setCurrentRole(claims.get("role", String.class));
        } catch (JwtException | IllegalArgumentException ex) {
            // 无效凭据按匿名请求处理，由下一层决定是否需要登录。
            BaseContext.removeCurrentId();
        }
        return true;
    }

    @Override
    public void afterCompletion(HttpServletRequest request, HttpServletResponse response,
                                Object handler, Exception ex) {
        BaseContext.removeCurrentId();
    }

    @Override
    public void afterConcurrentHandlingStarted(HttpServletRequest request, HttpServletResponse response,
                                               Object handler) {
        // 异步请求释放容器线程前清理上下文。
        BaseContext.removeCurrentId();
    }
}
