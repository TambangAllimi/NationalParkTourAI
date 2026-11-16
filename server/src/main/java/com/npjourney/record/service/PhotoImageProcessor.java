package com.npjourney.record.service;

import com.npjourney.common.embeddable.GeoPoint;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import javax.imageio.ImageIO;
import org.apache.commons.imaging.Imaging;
import org.apache.commons.imaging.common.ImageMetadata;
import org.apache.commons.imaging.formats.jpeg.JpegImageMetadata;
import org.apache.commons.imaging.formats.jpeg.exif.ExifRewriter;
import org.apache.commons.imaging.formats.tiff.TiffField;
import org.apache.commons.imaging.formats.tiff.TiffImageMetadata;
import org.apache.commons.imaging.formats.tiff.constants.ExifTagConstants;
import org.apache.commons.imaging.formats.tiff.constants.TiffDirectoryConstants;
import org.apache.commons.imaging.formats.tiff.constants.TiffDirectoryType;
import org.apache.commons.imaging.formats.tiff.taginfos.TagInfoAscii;
import org.apache.commons.imaging.formats.tiff.write.TiffOutputDirectory;
import org.apache.commons.imaging.formats.tiff.write.TiffOutputSet;
import org.springframework.stereotype.Component;

/** EXIF 촬영시간·GPS 를 읽고, 저장할 파일에서 위치 정보를 지운다(Apache Commons Imaging). */
@Component
public class PhotoImageProcessor {

    /** EXIF 2.31 OffsetTimeOriginal(ASCII 7바이트, 예: "+09:00"). alpha6 에는 상수가 없다. */
    static final TagInfoAscii OFFSET_TIME_ORIGINAL = new TagInfoAscii("OffsetTimeOriginal", 0x9011, 7,
            TiffDirectoryType.EXIF_DIRECTORY_EXIF_IFD);
    /** 오프셋이 없으면 서비스 지역(Asia/Seoul) 기준으로 본다. */
    static final ZoneOffset DEFAULT_OFFSET = ZoneOffset.ofHours(9);

    private static final DateTimeFormatter EXIF_DATE_TIME = DateTimeFormatter.ofPattern("yyyy:MM:dd HH:mm:ss");
    private static final String PNG_FORMAT_NAME = "png";

    /** 읽을 수 없으면 예외 대신 빈 값을 돌려준다. EXIF 는 JPEG 에서만 읽는다. */
    public PhotoMetadata read(byte[] bytes) {
        if (ImageFormat.detect(bytes).orElse(null) != ImageFormat.JPEG) {
            return PhotoMetadata.empty();
        }
        try {
            JpegImageMetadata metadata = jpegMetadataOf(bytes);
            if (metadata == null || metadata.getExif() == null) {
                return PhotoMetadata.empty();
            }
            return new PhotoMetadata(takenAtOf(metadata), gpsOf(metadata.getExif()));
        }
        catch (IOException | RuntimeException unreadable) {
            return PhotoMetadata.empty();
        }
    }

    /**
     * JPEG 는 GPS 디렉터리만 지우고 나머지 EXIF(회전 포함)는 유지한다. PNG 는 픽셀만 다시 써서 메타데이터를 없앤다.
     * 입력 배열은 바꾸지 않는다. 처리할 수 없는 이미지면 {@link UncheckedIOException} 을 던진다.
     */
    public byte[] withoutLocation(byte[] bytes, ImageFormat format) {
        try {
            return format == ImageFormat.PNG ? reencodePng(bytes) : stripJpegGps(bytes);
        }
        catch (IOException failure) {
            throw new UncheckedIOException(failure);
        }
    }

    // ---- 읽기 ----

    private static JpegImageMetadata jpegMetadataOf(byte[] bytes) throws IOException {
        ImageMetadata metadata = Imaging.getMetadata(bytes);
        return metadata instanceof JpegImageMetadata jpegMetadata ? jpegMetadata : null;
    }

    private static OffsetDateTime takenAtOf(JpegImageMetadata metadata) throws IOException {
        String dateTime = stringValue(metadata, ExifTagConstants.EXIF_TAG_DATE_TIME_ORIGINAL);
        if (dateTime == null) {
            return null;
        }
        String offset = stringValue(metadata, OFFSET_TIME_ORIGINAL);
        ZoneOffset zoneOffset = offset == null ? DEFAULT_OFFSET : ZoneOffset.of(offset);
        return LocalDateTime.parse(dateTime, EXIF_DATE_TIME).atOffset(zoneOffset);
    }

    private static String stringValue(JpegImageMetadata metadata, TagInfoAscii tag) throws IOException {
        TiffField field = metadata.findExifValueWithExactMatch(tag);
        if (field == null) {
            return null;
        }
        String value = field.getStringValue().strip();
        return value.isEmpty() ? null : value;
    }

    private static GeoPoint gpsOf(TiffImageMetadata exif) throws IOException {
        TiffImageMetadata.GpsInfo gps = exif.getGpsInfo();
        if (gps == null) {
            return null;
        }
        return new GeoPoint(gps.getLatitudeAsDegreesNorth(), gps.getLongitudeAsDegreesEast());
    }

    // ---- 위치 제거 ----

    private static byte[] stripJpegGps(byte[] bytes) throws IOException {
        JpegImageMetadata metadata = jpegMetadataOf(bytes);
        if (metadata == null || metadata.getExif() == null) {
            return bytes.clone();
        }
        TiffOutputSet original = metadata.getExif().getOutputSet();
        if (original.getGpsDirectory() == null) {
            return bytes.clone();
        }
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        new ExifRewriter().updateExifMetadataLossless(bytes, out, withoutGpsDirectory(original));
        return out.toByteArray();
    }

    /** GPS 디렉터리만 뺀 새 출력 세트. 루트의 GPS 포인터 태그도 지운다. */
    private static TiffOutputSet withoutGpsDirectory(TiffOutputSet original) throws IOException {
        TiffOutputSet result = new TiffOutputSet(original.byteOrder);
        for (TiffOutputDirectory directory : original.getDirectories()) {
            if (directory.getType() != TiffDirectoryConstants.DIRECTORY_TYPE_GPS) {
                result.addDirectory(directory);
            }
        }
        result.removeField(ExifTagConstants.EXIF_TAG_GPSINFO);
        return result;
    }

    private static byte[] reencodePng(byte[] bytes) throws IOException {
        BufferedImage image = ImageIO.read(new ByteArrayInputStream(bytes));
        if (image == null) {
            throw new IOException("PNG 를 읽을 수 없습니다.");
        }
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        if (!ImageIO.write(image, PNG_FORMAT_NAME, out)) {
            throw new IOException("PNG 를 쓸 수 없습니다.");
        }
        return out.toByteArray();
    }
}
