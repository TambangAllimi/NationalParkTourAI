package com.npjourney.record.config;

import java.nio.file.Path;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.ResourceHandlerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/** 업로드한 사진을 /uploads/photos/** 로 내보낸다(공개 경로는 PublicEndpoints). */
@Configuration
@EnableConfigurationProperties({PhotoProperties.class, PhotoMatchProperties.class})
public class PhotoWebConfig implements WebMvcConfigurer {

    static final String PUBLIC_PATH = "/uploads/photos/**";

    private final PhotoProperties properties;

    public PhotoWebConfig(PhotoProperties properties) {
        this.properties = properties;
    }

    @Override
    public void addResourceHandlers(ResourceHandlerRegistry registry) {
        String location = Path.of(properties.uploadDir()).toAbsolutePath().toUri().toString();
        registry.addResourceHandler(PUBLIC_PATH).addResourceLocations(location);
    }
}
