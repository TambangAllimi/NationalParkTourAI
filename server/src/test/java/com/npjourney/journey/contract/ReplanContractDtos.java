package com.npjourney.journey.contract;

import com.npjourney.common.enums.ReplanReason;
import com.npjourney.journey.dto.JourneyItemResponseDto;
import com.npjourney.journey.dto.ReplanProposalResponseDto;
import java.util.ArrayList;
import java.util.List;
import tools.jackson.databind.JsonNode;

/** replan.propose.json 의 data 예시를 응답 DTO 로 바꾼다(WebMvc 테스트가 오케스트레이터 mock 의 반환값으로 쓴다). */
public final class ReplanContractDtos {

	private ReplanContractDtos() {
	}

	private static List<JourneyItemResponseDto> items(JsonNode array) {
		List<JourneyItemResponseDto> items = new ArrayList<>();
		for (JsonNode node : array) {
			items.add(EditContractDtos.item(node));
		}
		return items;
	}

	public static ReplanProposalResponseDto proposal(JsonNode data) {
		List<ReplanReason> codes = new ArrayList<>();
		for (JsonNode code : data.get("reasonCodes")) {
			codes.add(ReplanReason.valueOf(code.stringValue()));
		}
		return new ReplanProposalResponseDto(items(data.get("before")), items(data.get("after")),
				EditContractDtos.timing(data.get("beforeTiming")), EditContractDtos.timing(data.get("afterTiming")),
				data.get("reasonText").stringValue(), codes);
	}
}
