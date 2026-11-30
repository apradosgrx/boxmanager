package com.boxmanager.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.method.support.HandlerMethodArgumentResolver;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import java.util.List;

@Configuration
public class WebConfig implements WebMvcConfigurer {

    private final boolean allowUserIdHeader;

    public WebConfig(@Value("${boxmanager.api.allow-user-id-header:false}") boolean allowUserIdHeader) {
        this.allowUserIdHeader = allowUserIdHeader;
    }

    @Override
    public void addArgumentResolvers(List<HandlerMethodArgumentResolver> resolvers) {
        resolvers.add(new ActingUserArgumentResolver(allowUserIdHeader));
    }
}
