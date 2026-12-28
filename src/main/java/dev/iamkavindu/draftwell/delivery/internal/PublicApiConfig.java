package dev.iamkavindu.draftwell.delivery.internal;

import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.filter.ShallowEtagHeaderFilter;

@Configuration(proxyBeanMethods = false)
class PublicApiConfig {

    /** Adds an ETag to each answer, and answers 304 when the caller already has it. */
    @Bean
    FilterRegistrationBean<ShallowEtagHeaderFilter> publicApiEtags() {
        FilterRegistrationBean<ShallowEtagHeaderFilter> registration =
                new FilterRegistrationBean<>(new ShallowEtagHeaderFilter());
        registration.addUrlPatterns("/api/v1/*");
        return registration;
    }
}
