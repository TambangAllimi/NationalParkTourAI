package com.npjourney.record.service;

import org.springframework.stereotype.Component;

/** EXIF 촬영시간·GPS 를 읽고, 저장할 파일에서 위치 정보를 지운다(Apache Commons Imaging). */
@Component
public class PhotoImageProcessor {

    /** 읽을 수 없으면 예외 대신 빈 값을 돌려준다. */
    public PhotoMetadata read(byte[] bytes) {
        throw new UnsupportedOperationException("S4 에서 구현");
    }

    /** JPEG 는 GPS 디렉터리만 지우고 나머지 EXIF(회전 포함)는 유지한다. PNG 는 픽셀만 다시 써서 메타데이터를 없앤다. */
    public byte[] withoutLocation(byte[] bytes, ImageFormat format) {
        throw new UnsupportedOperationException("S4 에서 구현");
    }
}
