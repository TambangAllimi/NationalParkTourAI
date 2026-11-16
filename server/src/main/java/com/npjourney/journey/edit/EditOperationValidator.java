package com.npjourney.journey.edit;

import com.npjourney.common.exception.BusinessException;
import com.npjourney.common.exception.ErrorCode;
import com.npjourney.journey.dto.JourneyEditOperationDto;
import com.npjourney.journey.dto.JourneyEditRequestDto;
import com.npjourney.journey.dto.JourneyItemAddRequestDto;
import com.npjourney.journey.dto.JourneyItemReorderRequestDto;
import com.npjourney.journey.dto.JourneyItemReplaceRequestDto;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;

/** 연산 type 별 필수·금지 필드의 교차 검증(형상 검증). 위반은 BusinessException(INVALID_REQUEST). */
public final class EditOperationValidator {

    static final String REMOVE_MESSAGE = "REMOVE 연산에는 itemId 만 필요합니다.";
    static final String REPLACE_MESSAGE = "REPLACE 연산에는 itemId 와 replace 가 필요합니다.";
    static final String REORDER_MESSAGE = "REORDER 연산에는 reorder 만 필요합니다.";
    static final String ADD_MESSAGE = "ADD 연산에는 add 만 필요합니다.";
    static final String DUPLICATE_ORDERED_IDS_MESSAGE = "orderedItemIds 에 중복된 itemId 가 있습니다.";
    static final String OPERATIONS_MESSAGE = "operations: 편집 연산은 1건 이상 20건 이하여야 합니다.";
    static final String TYPE_MESSAGE = "type: 필수 입력입니다.";

    private static final int MIN_AFTER_SEQ_NO = 0;

    private EditOperationValidator() {
    }

    /** 연산 배열 순서대로 검사하고 첫 위반을 던진다. 저장 상태는 보지 않는다. */
    public static void validateShape(JourneyEditRequestDto request) {
        List<JourneyEditOperationDto> operations = request.operations();
        if (operations == null || operations.isEmpty() || operations.stream().anyMatch(Objects::isNull)) {
            throw invalid(OPERATIONS_MESSAGE);
        }
        operations.forEach(EditOperationValidator::validateOperation);
    }

    private static void validateOperation(JourneyEditOperationDto operation) {
        if (operation.type() == null) {
            throw invalid(TYPE_MESSAGE);
        }
        switch (operation.type()) {
            case REMOVE -> requireShape(isRemoveShape(operation), REMOVE_MESSAGE);
            case REPLACE -> requireShape(isReplaceShape(operation), REPLACE_MESSAGE);
            case REORDER -> {
                requireShape(isReorderShape(operation), REORDER_MESSAGE);
                requireDistinct(operation.reorder().orderedItemIds());
            }
            case ADD -> requireShape(isAddShape(operation), ADD_MESSAGE);
        }
    }

    private static boolean isRemoveShape(JourneyEditOperationDto operation) {
        return operation.itemId() != null && operation.add() == null && operation.replace() == null
                && operation.reorder() == null;
    }

    private static boolean isReplaceShape(JourneyEditOperationDto operation) {
        JourneyItemReplaceRequestDto replace = operation.replace();
        return operation.itemId() != null && operation.add() == null && operation.reorder() == null
                && replace != null && replace.placeType() != null && replace.placeRefId() != null;
    }

    private static boolean isReorderShape(JourneyEditOperationDto operation) {
        JourneyItemReorderRequestDto reorder = operation.reorder();
        if (operation.itemId() != null || operation.add() != null || operation.replace() != null
                || reorder == null) {
            return false;
        }
        List<Long> ids = reorder.orderedItemIds();
        return ids != null && !ids.isEmpty() && ids.stream().noneMatch(Objects::isNull);
    }

    private static boolean isAddShape(JourneyEditOperationDto operation) {
        JourneyItemAddRequestDto add = operation.add();
        return operation.itemId() == null && operation.replace() == null && operation.reorder() == null
                && add != null && add.placeType() != null && add.placeRefId() != null
                && add.afterSeqNo() != null && add.afterSeqNo() >= MIN_AFTER_SEQ_NO;
    }

    private static void requireShape(boolean valid, String message) {
        if (!valid) {
            throw invalid(message);
        }
    }

    private static void requireDistinct(List<Long> orderedItemIds) {
        if (new HashSet<>(orderedItemIds).size() != orderedItemIds.size()) {
            throw invalid(DUPLICATE_ORDERED_IDS_MESSAGE);
        }
    }

    private static BusinessException invalid(String message) {
        return new BusinessException(ErrorCode.INVALID_REQUEST, message);
    }
}
