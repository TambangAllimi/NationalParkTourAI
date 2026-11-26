package com.npjourney.pipeline.search;

import static org.assertj.core.api.Assertions.assertThat;

import com.npjourney.TestcontainersConfiguration;
import com.npjourney.pipeline.fake.FakeCandidateSearch;
import com.npjourney.pipeline.port.CandidateSearch;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;

/** fake 프로필 컨텍스트에서는 실구현이 등록되지 않는다(AC-X1). NationalParkTourAiApplicationTests 와 같은 설정. */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
@ActiveProfiles("fake")
@DisplayName("fake 프로필 CandidateSearch 빈 등록")
class SearchProfileRegistrationTest {

	@Autowired
	ApplicationContext context;

	@Test
	@DisplayName("AC-X1 fake 프로필의 CandidateSearch 빈은 FakeCandidateSearch 1개뿐이고 CandidateSearchService 는 없다")
	void onlyFakeCandidateSearchIsRegistered() {
		Map<String, CandidateSearch> beans = context.getBeansOfType(CandidateSearch.class);

		assertThat(beans).hasSize(1);
		assertThat(beans.values()).singleElement().isInstanceOf(FakeCandidateSearch.class);
		assertThat(context.getBeanNamesForType(CandidateSearchService.class)).isEmpty();
	}
}
