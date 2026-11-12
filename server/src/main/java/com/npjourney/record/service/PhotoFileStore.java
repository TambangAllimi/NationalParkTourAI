package com.npjourney.record.service;

import com.npjourney.record.config.PhotoProperties;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** 사진 파일을 uploadDir 아래 {UUID}.{ext} 로 저장한다. 사용자 입력은 경로에 쓰지 않는다. */
@Component
@RequiredArgsConstructor
public class PhotoFileStore {

    static final String URL_PREFIX = "/uploads/photos/";

    private final PhotoProperties properties;

    /** 저장한 파일의 공개 URL(/uploads/photos/{UUID}.{ext})을 돌려준다. */
    public String save(byte[] bytes, ImageFormat format) {
        throw new UnsupportedOperationException("S4 에서 구현");
    }

    public void delete(String fileUrl) {
        throw new UnsupportedOperationException("S4 에서 구현");
    }
}
