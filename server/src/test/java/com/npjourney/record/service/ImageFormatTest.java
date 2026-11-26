package com.npjourney.record.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.npjourney.record.support.PhotoImages;
import java.nio.charset.StandardCharsets;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

@DisplayName("ImageFormat 매직 바이트 판정 (U3)")
class ImageFormatTest {

	@Test
	@DisplayName("U3 ImageIO 로 만든 JPEG·PNG 는 각각 JPEG·PNG 로 판정된다")
	void detectsGeneratedImages() {
		assertThat(ImageFormat.detect(PhotoImages.jpeg())).contains(ImageFormat.JPEG);
		assertThat(ImageFormat.detect(PhotoImages.png())).contains(ImageFormat.PNG);
	}

	@Test
	@DisplayName("U3 시그니처만 있으면 판정한다: FF D8 FF → JPEG, 89 50 4E 47 0D 0A 1A 0A → PNG")
	void detectsBySignatureOnly() {
		byte[] jpeg = {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0, 0, 0};
		byte[] png = {(byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 0, 0};

		assertThat(ImageFormat.detect(jpeg)).contains(ImageFormat.JPEG);
		assertThat(ImageFormat.detect(png)).contains(ImageFormat.PNG);
	}

	static Stream<Arguments> unsupported() {
		return Stream.of(
				Arguments.of("GIF89a", "GIF89a....".getBytes(StandardCharsets.US_ASCII)),
				Arguments.of("텍스트", "hello, this is not an image".getBytes(StandardCharsets.UTF_8)),
				Arguments.of("빈 배열", new byte[0]),
				Arguments.of("JPEG 앞 2바이트만", new byte[] {(byte) 0xFF, (byte) 0xD8}),
				Arguments.of("PNG 시그니처 7바이트만", new byte[] {(byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A}),
				Arguments.of("HEIC(ftypheic)", new byte[] {0, 0, 0, 0x18, 'f', 't', 'y', 'p', 'h', 'e', 'i', 'c'}));
	}

	@ParameterizedTest(name = "[{index}] {0}")
	@MethodSource("unsupported")
	@DisplayName("U3 JPEG·PNG 시그니처가 아니면(GIF·텍스트·빈 값·잘린 시그니처·HEIC) 빈 Optional 이다(예외 아님)")
	void rejectsOtherContent(String description, byte[] bytes) {
		assertThat(ImageFormat.detect(bytes)).isEmpty();
	}

	@Test
	@DisplayName("U3 저장 확장자는 JPEG=jpg, PNG=png 다")
	void extensions() {
		assertThat(ImageFormat.JPEG.extension()).isEqualTo("jpg");
		assertThat(ImageFormat.PNG.extension()).isEqualTo("png");
	}
}
