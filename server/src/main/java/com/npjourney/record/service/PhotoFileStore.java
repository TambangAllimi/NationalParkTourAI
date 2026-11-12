package com.npjourney.record.service;

import com.npjourney.record.config.PhotoProperties;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/** 사진 파일을 uploadDir 아래 {UUID}.{ext} 로 저장한다. 사용자 입력은 경로에 쓰지 않는다. */
@Slf4j
@Component
@RequiredArgsConstructor
public class PhotoFileStore {

    static final String URL_PREFIX = "/uploads/photos/";

    private final PhotoProperties properties;

    /** 저장한 파일의 공개 URL(/uploads/photos/{UUID}.{ext})을 돌려준다. */
    public String save(byte[] bytes, ImageFormat format) {
        String fileName = UUID.randomUUID() + "." + format.extension();
        try {
            Path directory = uploadDirectory();
            Files.createDirectories(directory);
            Files.write(directory.resolve(fileName), bytes, StandardOpenOption.CREATE_NEW);
        }
        catch (IOException failure) {
            throw new UncheckedIOException(failure);
        }
        return URL_PREFIX + fileName;
    }

    /** 저장 실패 뒤 정리용. uploadDir 바로 아래 파일만 지우고, 지우지 못하면 경고만 남긴다. */
    public void delete(String fileUrl) {
        if (fileUrl == null || !fileUrl.startsWith(URL_PREFIX)) {
            return;
        }
        Path directory = uploadDirectory();
        Path target = directory.resolve(fileUrl.substring(URL_PREFIX.length())).normalize();
        if (!directory.equals(target.getParent())) {
            log.warn("photo.file.delete.rejected reason=outside-upload-dir");
            return;
        }
        try {
            Files.deleteIfExists(target);
        }
        catch (IOException failure) {
            log.warn("photo.file.delete.failed fileUrl={}", fileUrl, failure);
        }
    }

    private Path uploadDirectory() {
        return Path.of(properties.uploadDir()).toAbsolutePath().normalize();
    }
}
