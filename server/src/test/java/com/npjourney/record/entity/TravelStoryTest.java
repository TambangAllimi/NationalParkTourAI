package com.npjourney.record.entity;

import static org.assertj.core.api.Assertions.assertThat;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** TravelStory 도메인 메서드(AC-ST-H5). Spring 없음. */
@DisplayName("TravelStory 도메인 메서드 (단위)")
class TravelStoryTest {

	private static TravelStory story(String contentOrNull, String diaryOrNull) {
		TravelStory story = TravelStory.create(null, contentOrNull);
		story.updateDiary(diaryOrNull);
		return story;
	}

	@ParameterizedTest(name = "AC-ST-H5 content={0}, diary={1} → hasContent={2}, isEmpty={3}")
	@CsvSource(nullValues = "NULL", value = {
			"본문, 일기, true, false",
			"본문, NULL, true, false",
			"NULL, 일기, false, false",
			"NULL, NULL, false, true"})
	void truthTable(String content, String diary, boolean hasContent, boolean isEmpty) {
		TravelStory story = story(content, diary);

		assertThat(story.hasContent()).isEqualTo(hasContent);
		assertThat(story.isEmpty()).isEqualTo(isEmpty);
	}

	@Test
	@DisplayName("AC-ST-H5 updateContent 는 본문만 바꾸고 일기·평가는 그대로 둔다")
	void updateContentKeepsOtherColumns() {
		TravelStory story = story("옛 본문", "일기");
		story.rate((short) 4, true);

		story.updateContent("  새 본문 ");

		assertThat(story.getContent()).isEqualTo("  새 본문 ");
		assertThat(story.getDiaryContent()).isEqualTo("일기");
		assertThat(story.getRating()).isEqualTo((short) 4);
		assertThat(story.getReuseIntent()).isTrue();
	}

	@Test
	@DisplayName("AC-ST-H5 rate(5, true) 후 rate(null, null) 이면 두 칸이 모두 지워진다")
	void rateNullClearsBoth() {
		TravelStory story = story("본문", null);
		story.rate((short) 5, true);

		story.rate(null, null);

		assertThat(story.getRating()).isNull();
		assertThat(story.getReuseIntent()).isNull();
		assertThat(story.getContent()).isEqualTo("본문");
	}

	@Test
	@DisplayName("AC-ST-H5 setter(set*) 메서드와 public 필드가 없다")
	void noSettersOrPublicFields() {
		assertThat(Stream.of(TravelStory.class.getDeclaredMethods()).map(Method::getName))
				.noneMatch(name -> name.startsWith("set"));
		assertThat(Stream.of(TravelStory.class.getDeclaredFields()).map(Field::getModifiers))
				.noneMatch(Modifier::isPublic);
	}
}
