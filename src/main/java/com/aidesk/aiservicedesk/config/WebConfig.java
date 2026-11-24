package com.aidesk.aiservicedesk.config;

import com.aidesk.aiservicedesk.interceptor.JwtInterceptor;
import com.aidesk.aiservicedesk.interceptor.LoginInterceptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

@Configuration
public class WebConfig implements WebMvcConfigurer {
    // 登录、注册接口确定后，在此添加对应的公开路径。
    private static final String[] PUBLIC_PATHS = {};

    @Autowired
    private JwtInterceptor jwtInterceptor;

    @Autowired
    private LoginInterceptor loginInterceptor;

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(jwtInterceptor).addPathPatterns("/**").order(0);
        registry.addInterceptor(loginInterceptor).addPathPatterns("/**")
                .excludePathPatterns(PUBLIC_PATHS).order(1);
    }
}
