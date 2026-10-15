package com.npjourney.journey.replan;

import com.npjourney.common.enums.ReplanReason;
import java.util.List;

/** 사유 코드별 변경 이유 문장(LLM 미호출)을 한 곳에 모은다. 여러 코드는 선언 순서대로 공백 한 칸으로 잇는다. */
public final class ReplanReasonText {

    private ReplanReasonText() {
    }

    public static String of(List<ReplanReason> normalizedCodes) {
        throw new UnsupportedOperationException("S4");
    }
}
