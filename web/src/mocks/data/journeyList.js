import { MOCK_JOURNEYS } from './journeys.js'

/*
  R-3 내 여행 목록 mock (JRN-03 GET /api/v1/journeys 자리)

  목록 한 줄 모양 (JourneySummaryResponseDto 임시. TODO(백엔드 확인): 설계서 DTO 명세에는 itemCount만 보여요)
  { journeyId, title, region, startDate, durationType, status, itemCount }
  - status: PLANNING | IN_PROGRESS | COMPLETED (설계서 JourneyStatus)
  - 여행기 유무(hasStory)는 여기 두지 않아요 → R-2 여행기 보관함(journeyStories.js)을 보고 판단해요.
  - 진행 상태는 M-1 진행 상태 보관함(journeyRuntimeStore)이 있으면 그 값이 우선이에요(api/journeyListApi.js).

  지난 여행 예시 2개(mock-past-*)는 기존 mock Journey(내장산 당일·덕유산 1박 2일)를 날짜만 앞당겨 복사했어요.
  장소·시간·제목은 원본 그대로이고 새 장소를 만들지 않았어요.
  TODO(④ 데이터 담당): 실제 저장 Journey(JRN-03 응답)로 바꾸면 이 파일은 지워요.
*/

// 원본 Journey를 다른 id·날짜로 복사 (일정 시각의 날짜만 바꿔요)
function copyJourney(source, { journeyId, startDate, nextDate, status }) {
  const text = JSON.stringify(source)
    .replaceAll('2026-10-25', nextDate)
    .replaceAll('2026-10-24', startDate)
  return { ...JSON.parse(text), journeyId, status }
}

// 목록에서만 쓰는 지난 여행 Journey (journeyApi.getJourney도 이 목록을 찾아봐요)
export const PAST_MOCK_JOURNEYS = {
  'mock-past-day': copyJourney(MOCK_JOURNEYS.DAY_TRIP, {
    journeyId: 'mock-past-day',
    startDate: '2026-10-10',
    nextDate: '2026-10-11',
    status: 'COMPLETED',
  }),
  'mock-past-night': copyJourney(MOCK_JOURNEYS.ONE_NIGHT, {
    journeyId: 'mock-past-night',
    startDate: '2026-10-03',
    nextDate: '2026-10-04',
    status: 'COMPLETED',
  }),
}

// 여행기를 미리 넣어 둘 지난 여행 (종료 + 여행기 있음 예시). 나머지 종료 여행은 여행기 없음 예시예요.
export const PAST_JOURNEY_WITH_STORY = 'mock-past-day'

function toSummary(journey, status) {
  return {
    journeyId: journey.journeyId,
    title: journey.title,
    region: journey.region,
    startDate: journey.startDate,
    durationType: journey.durationType,
    status,
    itemCount: journey.items.length,
  }
}

/*
  기본 목록 (최근 수정순 가정)
  - 덕유산 1박 2일: 계획 중
  - 내장산 당일: 진행 중 (B-1 기본 mock과 같은 Journey → M-1 진행 상태가 그대로 이어져요)
  - 지난 내장산 당일: 종료 + 여행기 있음
  - 지난 덕유산 1박 2일: 종료 + 여행기 없음
*/
export const MOCK_JOURNEY_LIST = [
  toSummary(MOCK_JOURNEYS.ONE_NIGHT, 'PLANNING'),
  toSummary(MOCK_JOURNEYS.DAY_TRIP, 'IN_PROGRESS'),
  toSummary(PAST_MOCK_JOURNEYS['mock-past-day'], 'COMPLETED'),
  toSummary(PAST_MOCK_JOURNEYS['mock-past-night'], 'COMPLETED'),
]
