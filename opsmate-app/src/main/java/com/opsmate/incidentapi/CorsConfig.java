package com.opsmate.incidentapi;

import static com.opsmate.common.OpsmateConstant.API_PATHS;


import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.CorsRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/** Lets the front-end dev server (React/Angular) call the API directly during development. */
@Configuration
@RequiredArgsConstructor
class CorsConfig implements WebMvcConfigurer {


    @Value("${opsmate.cors.allowed-origins:http://localhost:3000,http://localhost:4200}")
    private final String[] allowedOrigins;

    @Override
    public void addCorsMappings(CorsRegistry registry) {
        for (String path : API_PATHS) {
            registry.addMapping(path)
                    .allowedOrigins(allowedOrigins)
                    .allowedMethods("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS")
                    .allowedHeaders("*");
        }
    }
}
