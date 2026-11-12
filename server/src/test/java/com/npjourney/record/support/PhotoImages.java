package com.npjourney.record.support;

import java.awt.Color;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.zip.CRC32;
import javax.imageio.ImageIO;
import org.apache.commons.imaging.Imaging;
import org.apache.commons.imaging.ImagingException;
import org.apache.commons.imaging.common.ImageMetadata;
import org.apache.commons.imaging.formats.jpeg.JpegImageMetadata;
import org.apache.commons.imaging.formats.jpeg.exif.ExifRewriter;
import org.apache.commons.imaging.formats.tiff.TiffField;
import org.apache.commons.imaging.formats.tiff.TiffImageMetadata;
import org.apache.commons.imaging.formats.tiff.constants.ExifTagConstants;
import org.apache.commons.imaging.formats.tiff.constants.TiffDirectoryType;
import org.apache.commons.imaging.formats.tiff.constants.TiffTagConstants;
import org.apache.commons.imaging.formats.tiff.taginfos.TagInfoAscii;
import org.apache.commons.imaging.formats.tiff.write.TiffOutputDirectory;
import org.apache.commons.imaging.formats.tiff.write.TiffOutputSet;

/**
 * 테스트 이미지(8×8 JPEG·PNG)를 만들고 EXIF 를 쓰고 읽는 도우미. JPEG·PNG 픽셀은 ImageIO 로, EXIF 는 Commons Imaging 으로
 * 쓴다. alpha6 에는 OffsetTimeOriginal(0x9011) 상수가 없어 여기서 정의한다.
 */
public final class PhotoImages {

	/** EXIF 2.31 OffsetTimeOriginal(ASCII 7바이트, 예: "+09:00"). */
	public static final TagInfoAscii OFFSET_TIME_ORIGINAL = new TagInfoAscii("OffsetTimeOriginal", 0x9011, 7,
			TiffDirectoryType.EXIF_DIRECTORY_EXIF_IFD);
	/** 회전 90° 시계 방향(Orientation=6). 저장 후에도 남아야 하는 태그. */
	public static final short ORIENTATION_ROTATE_90 = (short) TiffTagConstants.ORIENTATION_VALUE_ROTATE_90_CW;

	private static final int SIZE = 8;
	private static final byte[] PNG_SIGNATURE = {(byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1A, '\n'};
	private static final int PNG_SIGNATURE_AND_IHDR_LENGTH = 8 + 4 + 4 + 13 + 4;

	private PhotoImages() {
	}

	/** EXIF 에 넣을 값. null 인 항목은 쓰지 않는다. dateTimeOriginal 은 EXIF 형식("yyyy:MM:dd HH:mm:ss"). */
	public record Exif(String dateTimeOriginal, String offsetTimeOriginal, Double lat, Double lng, Short orientation) {

		public static Exif none() {
			return new Exif(null, null, null, null, null);
		}

		public Exif taken(String value) {
			return new Exif(value, offsetTimeOriginal, lat, lng, orientation);
		}

		public Exif offset(String value) {
			return new Exif(dateTimeOriginal, value, lat, lng, orientation);
		}

		public Exif gps(double latitude, double longitude) {
			return new Exif(dateTimeOriginal, offsetTimeOriginal, latitude, longitude, orientation);
		}

		public Exif orientation(short value) {
			return new Exif(dateTimeOriginal, offsetTimeOriginal, lat, lng, value);
		}
	}

	/** EXIF 없는 8×8 JPEG. */
	public static byte[] jpeg() {
		return encode("jpg");
	}

	/** 메타데이터 청크 없는 8×8 PNG. */
	public static byte[] png() {
		return encode("png");
	}

	/** EXIF(촬영시간·오프셋·GPS·회전)를 넣은 8×8 JPEG. */
	public static byte[] jpeg(Exif exif) {
		try {
			TiffOutputSet outputSet = new TiffOutputSet();
			if (exif.orientation() != null) {
				outputSet.getOrCreateRootDirectory().add(TiffTagConstants.TIFF_TAG_ORIENTATION, exif.orientation());
			}
			TiffOutputDirectory exifDirectory = outputSet.getOrCreateExifDirectory();
			if (exif.dateTimeOriginal() != null) {
				exifDirectory.add(ExifTagConstants.EXIF_TAG_DATE_TIME_ORIGINAL, exif.dateTimeOriginal());
			}
			if (exif.offsetTimeOriginal() != null) {
				exifDirectory.add(OFFSET_TIME_ORIGINAL, exif.offsetTimeOriginal());
			}
			if (exif.lat() != null && exif.lng() != null) {
				outputSet.setGpsInDegrees(exif.lng(), exif.lat());
			}
			ByteArrayOutputStream out = new ByteArrayOutputStream();
			new ExifRewriter().updateExifMetadataLossless(jpeg(), out, outputSet);
			return out.toByteArray();
		}
		catch (IOException failure) {
			throw new UncheckedIOException(failure);
		}
	}

	/** PNG 의 IHDR 뒤에 tEXt 청크(keyword\0text)를 끼워 넣는다(메타데이터 제거 확인용). */
	public static byte[] pngWithText(String keyword, String text) {
		byte[] png = png();
		byte[] data = (keyword + "\0" + text).getBytes(StandardCharsets.ISO_8859_1);
		byte[] type = "tEXt".getBytes(StandardCharsets.US_ASCII);
		CRC32 crc = new CRC32();
		crc.update(type);
		crc.update(data);
		ByteBuffer chunk = ByteBuffer.allocate(4 + 4 + data.length + 4);
		chunk.putInt(data.length).put(type).put(data).putInt((int) crc.getValue());
		ByteArrayOutputStream out = new ByteArrayOutputStream();
		out.write(png, 0, PNG_SIGNATURE_AND_IHDR_LENGTH);
		out.writeBytes(chunk.array());
		out.write(png, PNG_SIGNATURE_AND_IHDR_LENGTH, png.length - PNG_SIGNATURE_AND_IHDR_LENGTH);
		return out.toByteArray();
	}

	/** bytes 가 ImageIO 로 읽히는 이미지면 그 이미지, 아니면 null. */
	public static BufferedImage decode(byte[] bytes) {
		try {
			return ImageIO.read(new java.io.ByteArrayInputStream(bytes));
		}
		catch (IOException failure) {
			return null;
		}
	}

	public static boolean isPng(byte[] bytes) {
		return bytes.length >= PNG_SIGNATURE.length
				&& Arrays.equals(Arrays.copyOf(bytes, PNG_SIGNATURE.length), PNG_SIGNATURE);
	}

	/** JPEG 의 GPS 정보(없으면 null). */
	public static TiffImageMetadata.GpsInfo gpsOf(byte[] jpeg) {
		TiffImageMetadata exif = exifOf(jpeg);
		try {
			return exif == null ? null : exif.getGpsInfo();
		}
		catch (ImagingException failure) {
			throw new IllegalStateException(failure);
		}
	}

	/** JPEG 의 DateTimeOriginal 문자열(없으면 null). */
	public static String dateTimeOriginalOf(byte[] jpeg) {
		return stringField(jpeg, ExifTagConstants.EXIF_TAG_DATE_TIME_ORIGINAL);
	}

	/** JPEG 의 Orientation 값(없으면 null). */
	public static Integer orientationOf(byte[] jpeg) {
		JpegImageMetadata metadata = jpegMetadata(jpeg);
		TiffField field = metadata == null ? null : metadata.findExifValueWithExactMatch(TiffTagConstants.TIFF_TAG_ORIENTATION);
		try {
			return field == null ? null : field.getIntValue();
		}
		catch (ImagingException failure) {
			throw new IllegalStateException(failure);
		}
	}

	private static String stringField(byte[] jpeg, TagInfoAscii tag) {
		JpegImageMetadata metadata = jpegMetadata(jpeg);
		TiffField field = metadata == null ? null : metadata.findExifValueWithExactMatch(tag);
		try {
			return field == null ? null : field.getStringValue();
		}
		catch (ImagingException failure) {
			throw new IllegalStateException(failure);
		}
	}

	private static TiffImageMetadata exifOf(byte[] jpeg) {
		JpegImageMetadata metadata = jpegMetadata(jpeg);
		return metadata == null ? null : metadata.getExif();
	}

	private static JpegImageMetadata jpegMetadata(byte[] jpeg) {
		try {
			ImageMetadata metadata = Imaging.getMetadata(jpeg);
			return metadata instanceof JpegImageMetadata jpegMetadata ? jpegMetadata : null;
		}
		catch (IOException failure) {
			throw new UncheckedIOException(failure);
		}
	}

	private static byte[] encode(String format) {
		BufferedImage image = new BufferedImage(SIZE, SIZE, BufferedImage.TYPE_INT_RGB);
		for (int x = 0; x < SIZE; x++) {
			for (int y = 0; y < SIZE; y++) {
				image.setRGB(x, y, new Color(x * 30, y * 30, 120).getRGB());
			}
		}
		try {
			ByteArrayOutputStream out = new ByteArrayOutputStream();
			ImageIO.write(image, format, out);
			return out.toByteArray();
		}
		catch (IOException failure) {
			throw new UncheckedIOException(failure);
		}
	}
}
