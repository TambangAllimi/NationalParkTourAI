package com.npjourney.place.service;

import com.npjourney.common.exception.BusinessException;
import com.npjourney.common.exception.ErrorCode;
import com.npjourney.place.dto.PoiSnapshot;
import com.npjourney.place.repository.LocalPoiRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class PoiSnapshotReader {
    private final LocalPoiRepository repository;

    @Transactional(readOnly = true)
    public PoiSnapshot read(Long id) {
        var poi = repository.findById(id).orElseThrow(() -> new BusinessException(ErrorCode.PLACE_NOT_FOUND));
        var point = poi.getPoint();
        var ref = poi.getExternalRef();
        return new PoiSnapshot(poi.getPoiId(), poi.getName(), poi.getRegion().dbValue(), poi.getCategory(),
                poi.getAddress(), point == null ? null : point.getLat(), point == null ? null : point.getLng(),
                poi.getImageUrl(), poi.getDescription(), ref == null ? null : ref.getProvider(),
                ref == null ? null : ref.getExternalId());
    }
}
