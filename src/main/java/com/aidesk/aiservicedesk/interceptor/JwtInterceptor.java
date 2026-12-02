package com.aidesk.aiservicedesk.interceptor;

import com.aidesk.aiservicedesk.common.BaseContext;
import com.aidesk.aiservicedesk.common.JwtUtil;
import io.jsonwebtoken.JwtException;
import jakarta.servlet.DispatcherType;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.AsyncHandlerInterceptor;

@Component
public class JwtInterceptor implements AsyncHandlerInterceptor {
    private static final String BEARER_PREFIX = "Bearer ";
    private static final String ACCESS_TOKEN_HEADER = "X-Access-Token";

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
            Long userId = Long.valueOf(claims.getSubject());
            String role = claims.get("role", String.class);
            if (role == null || role.isBlank()) {
                return true;
            }
            BaseContext.setCurrentId(userId);
            BaseContext.setCurrentRole(role);
        } catch (JwtException | IllegalArgumentException ex) {
            // 无效凭据按匿名请求处理，由下一层决定是否需要登录。
            BaseContext.removeCurrentId();
            return true;
        }
        //第一次token校验成功
        // 只在首次 HTTP 分发时续签，异步请求再次分发时仅恢复登录上下文。返回新的token,这个token放在自定义请求头里，由前端放在请求头里
        if (request.getDispatcherType() == DispatcherType.REQUEST) {
            String renewed = jwtUtil.generateToken(BaseContext.getCurrentId(), BaseContext.getCurrentRole());
            response.setHeader(ACCESS_TOKEN_HEADER, renewed);
            response.addHeader(HttpHeaders.ACCESS_CONTROL_EXPOSE_HEADERS, ACCESS_TOKEN_HEADER);
            response.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");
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
