package com.aidesk.aiservicedesk.config;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

@Getter
@Setter
@Component
@ConfigurationProperties(prefix = "jwt")
public class JwtProperties {
    /** Base64 编码的随机签名密钥。 */
    private String secret;
    /** Token 有效期，单位为毫秒。 */
    private long expiration;
}
