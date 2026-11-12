package com.npjourney.record.service;

import java.util.Optional;

/** 받는 이미지 형식. 확장자가 아니라 내용(매직 바이트)으로 판정한다. */
public enum ImageFormat {

    JPEG("jpg"),
    PNG("png");

    private final String extension;

    ImageFormat(String extension) {
        this.extension = extension;
    }

    public String extension() {
        return extension;
    }

    public static Optional<ImageFormat> detect(byte[] bytes) {
        throw new UnsupportedOperationException("S4 에서 구현");
    }
}
