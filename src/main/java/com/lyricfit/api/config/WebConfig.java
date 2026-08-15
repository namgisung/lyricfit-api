package com.lyricfit.api.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.CorsRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

@Configuration
public class WebConfig implements WebMvcConfigurer {

    /** application.yml 의 lyricfit.cors.allowed-origins 로 관리. 와일드카드 쓰지 말 것. */
    @Value("${lyricfit.cors.allowed-origins}")
    private String[] allowedOrigins;

    @Override
    public void addCorsMappings(CorsRegistry registry) {
        registry.addMapping("/v1/**")
                .allowedOrigins(allowedOrigins)
                .allowedMethods("GET", "POST", "OPTIONS")
                .allowedHeaders("*")
                .maxAge(3600);
    }

    /**
     * SSE 전용 스레드풀.
     * 톰캣 요청 스레드를 붙잡고 있으면 동시 접속 몇 명에 서버가 막힌다.
     * 가상 스레드라 LLM 대기가 길어도 스레드 수가 문제되지 않는다. (Java 21)
     */
    @Bean(destroyMethod = "shutdown")
    public ExecutorService sseExecutor() {
        return Executors.newVirtualThreadPerTaskExecutor();
    }
}
