package com.npjourney.record.service;

import com.npjourney.common.security.CurrentUserProvider;
import com.npjourney.journey.repository.JourneyRepository;
import com.npjourney.record.config.PhotoMatchProperties;
import com.npjourney.record.config.PhotoProperties;
import com.npjourney.record.dto.PhotoResponseDto;
import com.npjourney.record.repository.PhotoRepository;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

/** PHO-01~04. 사진 저장·매칭·메모. 좌표와 메모는 로그에 남기지 않는다. */
@Service
@Transactional
@RequiredArgsConstructor
public class PhotoService {

    private final PhotoRepository photoRepository;
    private final JourneyRepository journeyRepository;
    private final CurrentUserProvider currentUserProvider;
    private final PhotoImageProcessor imageProcessor;
    private final PhotoFileStore fileStore;
    private final PhotoProperties photoProperties;
    private final PhotoMatchProperties matchProperties;

    public PhotoResponseDto upload(UUID journeyId, MultipartFile file, String memo, String takenAtOverride) {
        throw new UnsupportedOperationException("S4 에서 구현");
    }

    public List<PhotoResponseDto> autoMatch(UUID journeyId) {
        throw new UnsupportedOperationException("S4 에서 구현");
    }

    public PhotoResponseDto match(Long photoId, Long journeyItemId) {
        throw new UnsupportedOperationException("S4 에서 구현");
    }

    public PhotoResponseDto updateMemo(Long photoId, String memo) {
        throw new UnsupportedOperationException("S4 에서 구현");
    }
}
