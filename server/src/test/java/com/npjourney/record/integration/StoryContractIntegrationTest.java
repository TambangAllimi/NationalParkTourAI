package com.npjourney.record.integration;

import static com.npjourney.record.support.StoryFixtures.TRIP_MEMO;
import static org.assertj.core.api.Assertions.assertThat;

import com.npjourney.auth.support.ApiJson;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

/** STY-01~05 성공 응답 data 키 집합 = 계약 JSON(PR #10) responses.2xx.data 키 집합(AC-ST-G11). */
@DisplayName("STY-01~05 계약 키 집합 (통합: docs/contracts/story.*.json)")
class StoryContractIntegrationTest extends StoryIntegrationSupport {

	private void assertContractKeys(JsonNode data, String contractFile, String status) {
		assertThat(ApiJson.keys(data)).as(contractFile)
				.isEqualTo(ApiJson.contractKeys(contractFile, "/responses/" + status + "/data"));
		assertThat(ApiJson.keys(data)).doesNotContain("generatedContent");
	}

	@Test
	@DisplayName("AC-ST-G11 STY-01·02·03·04·05 성공 응답의 data 키 집합이 각 계약 파일과 같고 generatedContent 가 없다")
	void successKeysMatchContracts() throws Exception {
		Caller owner = newGuest();
		UUID journeyId = insertJourneyWithItems(owner.userId(), TRIP_MEMO, true);
		String token = owner.token();

		assertContractKeys(ApiJson.successData(putDiary(token, journeyId, jsonBody("diaryContent", "일기")), 200),
				"story.diary.json", "200");
		assertContractKeys(ApiJson.successData(postStory(token, journeyId), 201), "story.create.json", "201");
		assertContractKeys(ApiJson.successData(getStory(token, journeyId), 200), "story.get.json", "200");
		assertContractKeys(ApiJson.successData(putContent(token, journeyId, jsonBody("content", "고친 본문")), 200),
				"story.update.json", "200");
		assertContractKeys(ApiJson.successData(putRating(token, journeyId, "{\"rating\":4,\"reuseIntent\":true}"),
				200), "story.rating.json", "200");
	}

	@Test
	@DisplayName("AC-ST-G11 계약 파일 5개의 성공 data 키 집합은 모두 같은 8키다")
	void contractsShareEightKeys() {
		var expected = ApiJson.contractKeys("story.create.json", "/responses/201/data");

		assertThat(expected).containsExactlyInAnyOrder("storyId", "journeyId", "content", "diaryContent", "rating",
				"reuseIntent", "createdAt", "updatedAt");
		for (String file : new String[] {"story.get.json", "story.update.json", "story.rating.json",
				"story.diary.json"}) {
			assertThat(ApiJson.contractKeys(file, "/responses/200/data")).as(file).isEqualTo(expected);
		}
	}
}
