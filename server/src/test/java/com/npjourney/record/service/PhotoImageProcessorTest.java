package com.npjourney.record.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import com.npjourney.record.support.PhotoImages;
import com.npjourney.record.support.PhotoImages.Exif;
import java.awt.image.BufferedImage;
import java.nio.charset.StandardCharsets;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Arrays;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

@DisplayName("PhotoImageProcessor EXIF 읽기·위치 제거 (U2, A2 바이트 수준)")
class PhotoImageProcessorTest {

	private static final String TAKEN = "2026:10:17 10:15:00";
	private static final double LAT = 35.4912;
	private static final double LNG = 126.8891;
	private static final double GPS_TOLERANCE = 1e-5;
	private static final ZoneOffset KST = ZoneOffset.ofHours(9);

	private final PhotoImageProcessor processor = new PhotoImageProcessor();

	// ---- read ----

	@Test
	@DisplayName("U2 OffsetTimeOriginal 이 있으면 그 오프셋으로 촬영시간을 만든다(+08:00)")
	void usesOffsetTimeOriginal() {
		byte[] jpeg = PhotoImages.jpeg(Exif.none().taken(TAKEN).offset("+08:00"));

		PhotoMetadata metadata = processor.read(jpeg);

		assertThat(metadata.takenAt()).isEqualTo(OffsetDateTime.of(2026, 10, 17, 10, 15, 0, 0, ZoneOffset.ofHours(8)));
	}

	@Test
	@DisplayName("U2 OffsetTimeOriginal 이 없으면 Asia/Seoul(+09:00)로 본다")
	void defaultsToSeoulOffset() {
		byte[] jpeg = PhotoImages.jpeg(Exif.none().taken(TAKEN));

		PhotoMetadata metadata = processor.read(jpeg);

		assertThat(metadata.takenAt()).isEqualTo(OffsetDateTime.of(2026, 10, 17, 10, 15, 0, 0, KST));
	}

	@Test
	@DisplayName("U2 GPS 가 있으면 위도·경도(도)를 읽는다")
	void readsGps() {
		byte[] jpeg = PhotoImages.jpeg(Exif.none().taken(TAKEN).gps(LAT, LNG));

		PhotoMetadata metadata = processor.read(jpeg);

		assertThat(metadata.gps()).isNotNull();
		assertThat(metadata.gps().getLat()).isCloseTo(LAT, within(GPS_TOLERANCE));
		assertThat(metadata.gps().getLng()).isCloseTo(LNG, within(GPS_TOLERANCE));
	}

	@Test
	@DisplayName("U2 촬영시간만 있고 GPS 가 없으면 gps=null, 촬영시간은 읽는다")
	void timeWithoutGps() {
		PhotoMetadata metadata = processor.read(PhotoImages.jpeg(Exif.none().taken(TAKEN)));

		assertThat(metadata.gps()).isNull();
		assertThat(metadata.takenAt()).isNotNull();
	}

	@Test
	@DisplayName("U2 EXIF 없는 JPEG 는 촬영시간·GPS 둘 다 null")
	void jpegWithoutExif() {
		assertThat(processor.read(PhotoImages.jpeg())).isEqualTo(PhotoMetadata.empty());
	}

	@Test
	@DisplayName("U2 PNG 는 촬영시간·GPS 둘 다 null")
	void pngHasNoMetadata() {
		assertThat(processor.read(PhotoImages.png())).isEqualTo(PhotoMetadata.empty());
	}

	@Test
	@DisplayName("U2 손상된 JPEG(시그니처 뒤가 쓰레기) → 예외 없이 촬영시간·GPS 둘 다 null")
	void corruptedJpegIsEmpty() {
		byte[] corrupted = new byte[64];
		corrupted[0] = (byte) 0xFF;
		corrupted[1] = (byte) 0xD8;
		corrupted[2] = (byte) 0xFF;
		Arrays.fill(corrupted, 3, corrupted.length, (byte) 0x5A);

		assertThat(processor.read(corrupted)).isEqualTo(PhotoMetadata.empty());
	}

	@Test
	@DisplayName("U2 EXIF 가 중간에 잘린 JPEG → 예외 없이 촬영시간·GPS 둘 다 null")
	void truncatedJpegIsEmpty() {
		byte[] full = PhotoImages.jpeg(Exif.none().taken(TAKEN).gps(LAT, LNG));
		byte[] truncated = Arrays.copyOf(full, 40);

		assertThat(processor.read(truncated)).isEqualTo(PhotoMetadata.empty());
	}

	// ---- withoutLocation ----

	@Test
	@DisplayName("A2 JPEG: GPS 는 지우고 DateTimeOriginal·Orientation 은 남기며 여전히 읽히는 JPEG 다")
	void jpegLosesOnlyGps() {
		byte[] original = PhotoImages.jpeg(Exif.none().taken(TAKEN).gps(LAT, LNG)
				.orientation(PhotoImages.ORIENTATION_ROTATE_90));

		byte[] stored = processor.withoutLocation(original, ImageFormat.JPEG);

		assertThat(PhotoImages.gpsOf(stored)).isNull();
		assertThat(PhotoImages.dateTimeOriginalOf(stored)).isEqualTo(TAKEN);
		assertThat(PhotoImages.orientationOf(stored)).isEqualTo((int) PhotoImages.ORIENTATION_ROTATE_90);
		assertThat(PhotoImages.decode(stored)).isNotNull();
		assertThat(processor.read(stored).gps()).isNull();
	}

	@Test
	@DisplayName("A2 JPEG: 입력 배열을 바꾸지 않는다(원본에는 GPS 가 그대로 있다)")
	void jpegInputIsNotMutated() {
		byte[] original = PhotoImages.jpeg(Exif.none().taken(TAKEN).gps(LAT, LNG));
		byte[] copy = original.clone();

		processor.withoutLocation(original, ImageFormat.JPEG);

		assertThat(original).isEqualTo(copy);
		assertThat(PhotoImages.gpsOf(original)).isNotNull();
	}

	@Test
	@DisplayName("A2 EXIF 없는 JPEG 도 그대로 읽히는 JPEG 로 돌려준다")
	void jpegWithoutExifStaysValid() {
		byte[] stored = processor.withoutLocation(PhotoImages.jpeg(), ImageFormat.JPEG);

		assertThat(PhotoImages.decode(stored)).isNotNull();
		assertThat(PhotoImages.gpsOf(stored)).isNull();
	}

	@Test
	@DisplayName("A2 PNG: 메타데이터 청크(tEXt)를 없애고 같은 크기·픽셀의 유효한 PNG 로 다시 쓴다")
	void pngIsRewrittenWithoutChunks() {
		byte[] original = PhotoImages.pngWithText("Location", "35.4912,126.8891");
		BufferedImage before = PhotoImages.decode(original);

		byte[] stored = processor.withoutLocation(original, ImageFormat.PNG);

		assertThat(PhotoImages.isPng(stored)).isTrue();
		assertThat(new String(stored, StandardCharsets.ISO_8859_1)).doesNotContain("tEXt").doesNotContain("35.4912");
		BufferedImage after = PhotoImages.decode(stored);
		assertThat(after).isNotNull();
		assertThat(after.getWidth()).isEqualTo(before.getWidth());
		assertThat(after.getHeight()).isEqualTo(before.getHeight());
		for (int x = 0; x < before.getWidth(); x++) {
			for (int y = 0; y < before.getHeight(); y++) {
				assertThat(after.getRGB(x, y)).as("(%d,%d)", x, y).isEqualTo(before.getRGB(x, y));
			}
		}
	}
}
