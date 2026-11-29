package edu.nju.jap.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "jap.jwt")
public class JwtProperties {
    private String secret;
    /** 未勾选「记住我」时的令牌有效期（小时） */
    private int expirationHours = 24;
    /** 勾选「记住我」时的令牌有效期（小时），默认 7 天 */
    private int rememberMeExpirationHours = 168;

    public String getSecret() {
        return secret;
    }

    public void setSecret(String secret) {
        this.secret = secret;
    }

    public int getExpirationHours() {
        return expirationHours;
    }

    public void setExpirationHours(int expirationHours) {
        this.expirationHours = expirationHours;
    }

    public int getRememberMeExpirationHours() {
        return rememberMeExpirationHours;
    }

    public void setRememberMeExpirationHours(int rememberMeExpirationHours) {
        this.rememberMeExpirationHours = rememberMeExpirationHours;
    }
}
