package com.npjourney.record.service;

import com.npjourney.common.enums.MatchStatus;
import com.npjourney.common.exception.BusinessException;
import com.npjourney.common.exception.ErrorCode;
import com.npjourney.common.security.CurrentUserProvider;
import com.npjourney.journey.entity.Journey;
import com.npjourney.journey.entity.JourneyItem;
import com.npjourney.journey.repository.JourneyRepository;
import com.npjourney.record.config.PhotoMatchProperties;
import com.npjourney.record.config.PhotoProperties;
import com.npjourney.record.dto.PhotoResponseDto;
import com.npjourney.record.entity.Photo;
import com.npjourney.record.repository.PhotoRepository;
import com.npjourney.user.entity.AppUser;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.time.OffsetDateTime;
import java.time.format.DateTimeParseException;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

/** PHO-01~04. 사진 저장·매칭·메모. 좌표와 메모·원본 파일명은 로그에 남기지 않는다. */
@Service
@Transactional
@RequiredArgsConstructor
public class PhotoService {

    static final int MEMO_MAX_LENGTH = 255;
    static final String MSG_FILE_REQUIRED = "file: 필수 입력입니다.";
    static final String MSG_UNSUPPORTED_FILE = "file: jpg, jpeg, png 파일만 올릴 수 있습니다.";
    static final String MSG_FILE_TOO_LARGE = "file: 10MB 이하 파일만 올릴 수 있습니다.";
    static final String MSG_MEMO_TOO_LONG = "memo: 메모는 255자 이하여야 합니다.";
    static final String MSG_OVERRIDE_FORMAT = "takenAtOverride: ISO-8601 형식이어야 합니다.";

    /** 허용 확장자(소문자) → 내용이 가져야 할 형식. */
    private static final Map<String, ImageFormat> FORMAT_BY_EXTENSION = Map.of(
            "jpg", ImageFormat.JPEG,
            "jpeg", ImageFormat.JPEG,
            "png", ImageFormat.PNG);

    /** takenAt 오름차순(null 맨 뒤), 같으면 photoId 오름차순. */
    private static final Comparator<Photo> RESPONSE_ORDER = Comparator
            .comparing(Photo::getTakenAt, Comparator.nullsLast(Comparator.naturalOrder()))
            .thenComparing(Photo::getPhotoId);

    private final PhotoRepository photoRepository;
    private final JourneyRepository journeyRepository;
    private final CurrentUserProvider currentUserProvider;
    private final PhotoImageProcessor imageProcessor;
    private final PhotoFileStore fileStore;
    private final PhotoProperties photoProperties;
    private final PhotoMatchProperties matchProperties;

    /** 입력 검사(file → memo → takenAtOverride) → Journey(404·403) → 내용 판정 → GPS 제거 저장 → 행 저장. */
    public PhotoResponseDto upload(UUID journeyId, MultipartFile file, String memo, String takenAtOverride) {
        ImageFormat expectedFormat = validateFile(file);
        validateMemo(memo);
        OffsetDateTime override = parseOverride(takenAtOverride);
        Journey journey = loadOwnedJourney(journeyId);

        byte[] bytes = readBytes(file);
        ImageFormat format = ImageFormat.detect(bytes)
                .filter(expectedFormat::equals)
                .orElseThrow(() -> invalid(MSG_UNSUPPORTED_FILE));
        PhotoMetadata metadata = imageProcessor.read(bytes);
        OffsetDateTime takenAt = override != null ? override : metadata.takenAt();
        String fileUrl = fileStore.save(stripLocation(bytes, format), format);

        Photo photo = Photo.create(journey, fileUrl, takenAt, metadata.gps());
        photo.changeMemo(memo);
        try {
            return PhotoResponseDto.from(photoRepository.saveAndFlush(photo));
        }
        catch (RuntimeException failure) {
            fileStore.delete(fileUrl);
            throw failure;
        }
    }

    /** PHO-05. Journey(404·403)를 확인하고 이 Journey 의 사진 전체를 PHO-02 와 같은 순서로 돌려준다. 아무것도 바꾸지 않는다. */
    @Transactional(readOnly = true)
    public List<PhotoResponseDto> list(UUID journeyId) {
        loadOwnedJourney(journeyId);
        return photoRepository.findByJourney_JourneyId(journeyId).stream()
                .sorted(RESPONSE_ORDER)
                .map(PhotoResponseDto::from)
                .toList();
    }

    /** 이 Journey 의 UNMATCHED 사진만 규칙으로 매칭하고, 사진 전체를 정렬해 돌려준다. */
    public List<PhotoResponseDto> autoMatch(UUID journeyId) {
        Journey journey = journeyRepository.findWithItemsByJourneyId(journeyId)
                .orElseThrow(() -> new BusinessException(ErrorCode.JOURNEY_NOT_FOUND));
        assertOwner(journey);

        List<Photo> photos = photoRepository.findByJourney_JourneyId(journeyId);
        List<Photo> unmatched = photos.stream()
                .filter(photo -> photo.getMatchStatus() == MatchStatus.UNMATCHED)
                .toList();
        Map<Long, JourneyItem> matches = new PhotoMatcher(matchProperties).match(unmatched, journey.getItems());
        unmatched.forEach(photo -> Optional.ofNullable(matches.get(photo.getPhotoId()))
                .ifPresent(photo::matchAutomatically));

        return photos.stream().sorted(RESPONSE_ORDER).map(PhotoResponseDto::from).toList();
    }

    /** 사진(404) → 사진의 Journey 소유(403) → 같은 Journey 의 항목(404) 순서로 확인하고 MANUAL 로 연결한다. */
    public PhotoResponseDto match(Long photoId, Long journeyItemId) {
        Photo photo = loadOwnedPhoto(photoId);
        JourneyItem item = photo.getJourney().findItem(journeyItemId)
                .orElseThrow(() -> new BusinessException(ErrorCode.JOURNEY_ITEM_NOT_FOUND));
        photo.matchManually(item);
        return PhotoResponseDto.from(photo);
    }

    /** null 이면 메모를 지운다. 길이 검사는 요청 DTO 에서 한다. */
    public PhotoResponseDto updateMemo(Long photoId, String memo) {
        Photo photo = loadOwnedPhoto(photoId);
        photo.changeMemo(memo);
        return PhotoResponseDto.from(photo);
    }

    // ---- 입력 검사 ----

    /** 파일 있음 → 확장자 → 용량 순서로 확인하고, 확장자가 요구하는 형식을 돌려준다. */
    private ImageFormat validateFile(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw invalid(MSG_FILE_REQUIRED);
        }
        ImageFormat expected = FORMAT_BY_EXTENSION.get(extensionOf(file.getOriginalFilename()));
        if (expected == null) {
            throw invalid(MSG_UNSUPPORTED_FILE);
        }
        if (file.getSize() > photoProperties.maxFileBytes()) {
            throw invalid(MSG_FILE_TOO_LARGE);
        }
        return expected;
    }

    /** 마지막 점 뒤를 소문자 확장자로 본다. 점이 없으면 빈 문자열. */
    private static String extensionOf(String filename) {
        if (filename == null) {
            return "";
        }
        int dot = filename.lastIndexOf('.');
        return dot < 0 ? "" : filename.substring(dot + 1).toLowerCase(Locale.ROOT);
    }

    private static void validateMemo(String memo) {
        if (memo != null && memo.length() > MEMO_MAX_LENGTH) {
            throw invalid(MSG_MEMO_TOO_LONG);
        }
    }

    /** 오프셋이 있는 ISO-8601 만 받는다. 값이 없거나 비어 있으면 null. */
    private static OffsetDateTime parseOverride(String takenAtOverride) {
        if (takenAtOverride == null || takenAtOverride.isBlank()) {
            return null;
        }
        try {
            return OffsetDateTime.parse(takenAtOverride.strip());
        }
        catch (DateTimeParseException malformed) {
            throw invalid(MSG_OVERRIDE_FORMAT);
        }
    }

    private static BusinessException invalid(String message) {
        return new BusinessException(ErrorCode.INVALID_REQUEST, message);
    }

    // ---- 파일 ----

    private static byte[] readBytes(MultipartFile file) {
        try {
            return file.getBytes();
        }
        catch (IOException failure) {
            throw new UncheckedIOException(failure);
        }
    }

    /** 위치 정보를 지울 수 없는 이미지는 저장하지 않고 지원하지 않는 파일로 거절한다. */
    private byte[] stripLocation(byte[] bytes, ImageFormat format) {
        try {
            return imageProcessor.withoutLocation(bytes, format);
        }
        catch (UncheckedIOException unprocessable) {
            throw invalid(MSG_UNSUPPORTED_FILE);
        }
    }

    // ---- 조회·소유 ----

    private Journey loadOwnedJourney(UUID journeyId) {
        Journey journey = journeyRepository.findById(journeyId)
                .orElseThrow(() -> new BusinessException(ErrorCode.JOURNEY_NOT_FOUND));
        assertOwner(journey);
        return journey;
    }

    private Photo loadOwnedPhoto(Long photoId) {
        Photo photo = photoRepository.findById(photoId)
                .orElseThrow(() -> new BusinessException(ErrorCode.PHOTO_NOT_FOUND));
        assertOwner(photo.getJourney());
        return photo;
    }

    /** 소유자가 없는 Journey 는 누구에게나 403 이다. */
    private void assertOwner(Journey journey) {
        AppUser owner = journey.getUser();
        currentUserProvider.assertOwner(owner == null ? null : owner.getUserId());
    }
}
