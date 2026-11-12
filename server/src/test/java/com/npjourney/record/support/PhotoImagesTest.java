package com.npjourney.record.support;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import com.npjourney.record.support.PhotoImages.Exif;
import java.nio.charset.StandardCharsets;
import org.apache.commons.imaging.formats.tiff.TiffImageMetadata;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 테스트 픽스처 자체 검증: RED 가 픽스처 결함이 아니라 구현 부재 때문임을 보장한다. */
@DisplayName("PhotoImages 테스트 픽스처 자체 검증")
class PhotoImagesTest {

	@Test
	@DisplayName("EXIF JPEG 에는 DateTimeOriginal·Orientation·GPS 가 들어 있고 ImageIO 로 읽힌다")
	void exifJpegCarriesTags() throws Exception {
		byte[] jpeg = PhotoImages.jpeg(Exif.none().taken("2026:10:17 10:15:00").offset("+08:00").gps(35.4912, 126.8891)
				.orientation(PhotoImages.ORIENTATION_ROTATE_90));

		TiffImageMetadata.GpsInfo gps = PhotoImages.gpsOf(jpeg);
		assertThat(gps).isNotNull();
		assertThat(gps.getLatitudeAsDegreesNorth()).isCloseTo(35.4912, within(1e-5));
		assertThat(gps.getLongitudeAsDegreesEast()).isCloseTo(126.8891, within(1e-5));
		assertThat(PhotoImages.dateTimeOriginalOf(jpeg)).isEqualTo("2026:10:17 10:15:00");
		assertThat(PhotoImages.orientationOf(jpeg)).isEqualTo(6);
		assertThat(new String(jpeg, StandardCharsets.ISO_8859_1)).contains("+08:00");
		assertThat(PhotoImages.decode(jpeg)).isNotNull();
	}

	@Test
	@DisplayName("기본 JPEG·PNG 에는 EXIF·GPS 가 없고, tEXt 를 넣은 PNG 도 ImageIO 로 읽힌다")
	void plainImages() {
		assertThat(PhotoImages.gpsOf(PhotoImages.jpeg())).isNull();
		assertThat(PhotoImages.isPng(PhotoImages.png())).isTrue();
		byte[] withText = PhotoImages.pngWithText("Location", "35.4912,126.8891");
		assertThat(new String(withText, StandardCharsets.ISO_8859_1)).contains("tEXt").contains("35.4912");
		assertThat(PhotoImages.decode(withText)).isNotNull();
	}
}
