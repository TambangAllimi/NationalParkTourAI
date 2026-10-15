package com.npjourney.journey.edit;

import com.npjourney.common.enums.AddedVia;
import com.npjourney.common.enums.PlaceType;
import com.npjourney.common.exception.BusinessException;
import com.npjourney.common.exception.ErrorCode;
import com.npjourney.journey.dto.JourneyEditOperationDto;
import com.npjourney.journey.dto.JourneyItemAddRequestDto;
import com.npjourney.journey.dto.JourneyItemReorderRequestDto;
import com.npjourney.journey.dto.JourneyItemReplaceRequestDto;
import com.npjourney.journey.edit.WorkingItem.Kind;
import com.npjourney.pipeline.dto.PlaceCandidateDto;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/** 작업 목록에 연산 1건을 적용해 새 목록을 만든다(순수 함수, DB·포트·시계를 모른다). */
public final class EditOperationApplier {

    static final String COMPLETED_MESSAGE = "완료한 항목은 삭제·교체·순서 변경할 수 없습니다.";
    static final String BEFORE_COMPLETED_MESSAGE = "완료한 항목보다 앞선 구간은 변경할 수 없습니다.";
    static final String ADD_BEFORE_COMPLETED_MESSAGE = "완료한 항목보다 앞에는 장소를 추가할 수 없습니다.";
    static final String RANGE_MESSAGE = "afterSeqNo 는 0 이상 현재 항목 수 이하여야 합니다.";
    static final String DUPLICATE_PLACE_MESSAGE = "이미 일정에 있는 장소입니다.";
    static final String PERMUTATION_MESSAGE = "순서 변경에는 모든 항목의 itemId 를 한 번씩 보내야 합니다.";
    static final String REORDER_AFTER_ADD_MESSAGE =
            "새로 추가한 항목이 있으면 순서를 변경할 수 없습니다. 순서 변경 연산을 먼저 보내세요.";

    private EditOperationApplier() {
    }

    /**
     * @param working 현재 작업 목록(불변, 수정하지 않는다)
     * @param frozenCount 완료 접두 구간의 길이(마지막 완료 항목의 인덱스 + 1, 없으면 0)
     * @param op 적용할 연산
     * @param lookup ADD·REPLACE 대상 장소 조회
     * @return 연산이 적용된 새 목록
     */
    public static List<WorkingItem> apply(List<WorkingItem> working, int frozenCount, JourneyEditOperationDto op,
            PlaceLookup lookup) {
        return switch (op.type()) {
            case REMOVE -> remove(working, frozenCount, op.itemId());
            case REPLACE -> replace(working, frozenCount, op.itemId(), op.replace(), lookup);
            case REORDER -> reorder(working, frozenCount, op.reorder());
            case ADD -> add(working, frozenCount, op.add(), lookup);
        };
    }

    private static List<WorkingItem> remove(List<WorkingItem> working, int frozenCount, Long itemId) {
        int index = requireEditableIndex(working, frozenCount, itemId);
        List<WorkingItem> result = new ArrayList<>(working);
        result.remove(index);
        return result;
    }

    private static List<WorkingItem> replace(List<WorkingItem> working, int frozenCount, Long itemId,
            JourneyItemReplaceRequestDto replace, PlaceLookup lookup) {
        int index = requireEditableIndex(working, frozenCount, itemId);
        PlaceCandidateDto place = lookup.resolve(replace.placeType(), replace.placeRefId());
        requireNewPlace(working, place);
        List<WorkingItem> result = new ArrayList<>(working);
        result.set(index, newItem(working.get(index).key(), Kind.REPLACED, AddedVia.EDIT, place));
        return result;
    }

    private static List<WorkingItem> add(List<WorkingItem> working, int frozenCount, JourneyItemAddRequestDto add,
            PlaceLookup lookup) {
        int afterSeqNo = add.afterSeqNo();
        if (afterSeqNo < frozenCount) {
            throw invalid(ADD_BEFORE_COMPLETED_MESSAGE);
        }
        if (afterSeqNo > working.size()) {
            throw invalid(RANGE_MESSAGE);
        }
        PlaceCandidateDto place = lookup.resolve(add.placeType(), add.placeRefId());
        requireNewPlace(working, place);
        List<WorkingItem> result = new ArrayList<>(working);
        result.add(afterSeqNo, newItem(null, Kind.ADDED, AddedVia.LOCAL_ADD, place));
        return result;
    }

    /** 규칙 1(404) → 규칙 9(새 항목 뒤 순서 변경) → 규칙 8(전체 순열) → 규칙 2·3(완료 접두 구간) 순으로 확인한다. */
    private static List<WorkingItem> reorder(List<WorkingItem> working, int frozenCount,
            JourneyItemReorderRequestDto reorder) {
        List<Long> orderedIds = reorder.orderedItemIds();
        Map<Long, WorkingItem> byKey = keyedItems(working);
        orderedIds.forEach(id -> requireKnown(byKey, id));
        if (working.stream().anyMatch(item -> item.kind() == Kind.ADDED)) {
            throw invalid(REORDER_AFTER_ADD_MESSAGE);
        }
        Set<Long> distinctIds = new HashSet<>(orderedIds);
        if (orderedIds.size() != working.size() || distinctIds.size() != working.size()) {
            throw invalid(PERMUTATION_MESSAGE);
        }
        requireFrozenPrefixInPlace(working, frozenCount, orderedIds);
        return orderedIds.stream().map(byKey::get).toList();
    }

    private static void requireFrozenPrefixInPlace(List<WorkingItem> working, int frozenCount,
            List<Long> orderedIds) {
        boolean completedMoved = false;
        boolean uncompletedMoved = false;
        for (int index = 0; index < frozenCount; index++) {
            WorkingItem current = working.get(index);
            if (current.key().equals(orderedIds.get(index))) {
                continue;
            }
            completedMoved |= current.completed();
            uncompletedMoved |= !current.completed();
        }
        if (completedMoved) {
            throw invalid(COMPLETED_MESSAGE);
        }
        if (uncompletedMoved) {
            throw invalid(BEFORE_COMPLETED_MESSAGE);
        }
    }

    /** itemId 가 작업 목록의 키인지(404), 완료 항목이 아닌지·완료 접두 구간 밖인지(400) 확인하고 위치를 돌려준다. */
    private static int requireEditableIndex(List<WorkingItem> working, int frozenCount, Long itemId) {
        int index = indexOfKey(working, itemId);
        if (index < 0) {
            throw new BusinessException(ErrorCode.JOURNEY_ITEM_NOT_FOUND);
        }
        if (working.get(index).completed()) {
            throw invalid(COMPLETED_MESSAGE);
        }
        if (index < frozenCount) {
            throw invalid(BEFORE_COMPLETED_MESSAGE);
        }
        return index;
    }

    private static int indexOfKey(List<WorkingItem> working, Long itemId) {
        for (int index = 0; index < working.size(); index++) {
            if (itemId.equals(working.get(index).key())) {
                return index;
            }
        }
        return -1;
    }

    private static Map<Long, WorkingItem> keyedItems(List<WorkingItem> working) {
        return working.stream().filter(item -> item.key() != null)
                .collect(Collectors.toMap(WorkingItem::key, Function.identity()));
    }

    private static void requireKnown(Map<Long, WorkingItem> byKey, Long itemId) {
        if (!byKey.containsKey(itemId)) {
            throw new BusinessException(ErrorCode.JOURNEY_ITEM_NOT_FOUND);
        }
    }

    private static void requireNewPlace(List<WorkingItem> working, PlaceCandidateDto place) {
        PlaceType placeType = place.placeType();
        boolean alreadyPresent = working.stream().anyMatch(
                item -> item.placeType() == placeType && item.placeRefId().equals(place.placeRefId()));
        if (alreadyPresent) {
            throw invalid(DUPLICATE_PLACE_MESSAGE);
        }
    }

    /** 체류는 stayMin → durationMin 순으로 쓸 수 있는 값을 durationMin 에 담아 두면 정책이 같은 결과를 낸다. */
    private static WorkingItem newItem(Long key, Kind kind, AddedVia addedVia, PlaceCandidateDto place) {
        return new WorkingItem(key, kind, place.placeType(), place.placeRefId(), place.name(), place.category(),
                place.point(), place.source(), place.sourceUrl(), stayHintOf(place), false, null, addedVia, null, null,
                null, false);
    }

    private static Integer stayHintOf(PlaceCandidateDto place) {
        Integer stayMin = place.stayMin();
        return stayMin != null && stayMin >= 0 ? stayMin : place.durationMin();
    }

    private static BusinessException invalid(String message) {
        return new BusinessException(ErrorCode.INVALID_REQUEST, message);
    }
}
