package com.npjourney.record.service;

import java.util.Arrays;
import java.util.Optional;

/** 받는 이미지 형식. 확장자가 아니라 내용(매직 바이트)으로 판정한다. */
public enum ImageFormat {

    JPEG("jpg", new byte[] {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF}),
    PNG("png", new byte[] {(byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A});

    private final String extension;
    private final byte[] signature;

    ImageFormat(String extension, byte[] signature) {
        this.extension = extension;
        this.signature = signature;
    }

    public String extension() {
        return extension;
    }

    public static Optional<ImageFormat> detect(byte[] bytes) {
        if (bytes == null) {
            return Optional.empty();
        }
        return Arrays.stream(values()).filter(format -> format.startsWithSignature(bytes)).findFirst();
    }

    private boolean startsWithSignature(byte[] bytes) {
        return bytes.length >= signature.length
                && Arrays.equals(bytes, 0, signature.length, signature, 0, signature.length);
    }
}
