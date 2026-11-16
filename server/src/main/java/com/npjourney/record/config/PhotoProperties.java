package com.npjourney.record.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/** 사진 저장 설정. 값이 없으면 기본값을 쓴다. */
@ConfigurationProperties("app.photo")
public record PhotoProperties(String uploadDir, Long maxFileBytes) {

    static final String DEFAULT_UPLOAD_DIR = "uploads/photos";
    static final long DEFAULT_MAX_FILE_BYTES = 10L * 1024 * 1024;

    public PhotoProperties {
        uploadDir = uploadDir == null || uploadDir.isBlank() ? DEFAULT_UPLOAD_DIR : uploadDir;
        maxFileBytes = maxFileBytes == null ? DEFAULT_MAX_FILE_BYTES : maxFileBytes;
    }
}
