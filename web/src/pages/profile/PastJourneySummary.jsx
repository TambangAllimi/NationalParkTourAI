import { dateText, regionText } from '../journey-list/journeyListHelpers.js'
import { computeJourneyStats, countsText } from './profileHelpers.js'
import { PROFILE_COPY } from './profileOptions.js'

/*
  과거 여정 한눈에 보기 (Figma 카드 자리)
  - 셀 수 있는 값만 보여줘요. (실제 모드: JRN-03 목록 + 마친 여행의 JRN-02 상세 / mock: 진행 상태 보관함)
  - 걸음 수(보행량)는 데이터가 없어서 숫자를 만들지 않아요 → '데이터 연동 예정'
  - 마친 여행을 누르면 R-3 카드와 같은 곳으로 가요(여행기 있음 → R-2 읽기, 없음 → R-1 기록)
*/
function PastJourneySummary({ status, journeys, onOpenJourney }) {
  const stats = computeJourneyStats(journeys)
  const completed = journeys.filter((journey) => journey.status === 'COMPLETED')

  return (
    <section className="r4-history" aria-labelledby="r4-history-title" aria-busy={status === 'LOADING'}>
      <h3 className="r4-history-title" id="r4-history-title">
        {PROFILE_COPY.historyTitle}
      </h3>

      {status === 'LOADING' && <p className="r4-history-line">지난 여행을 모으는 중이에요.</p>}
      {status === 'ERROR' && <p className="r4-history-line">지난 여행을 불러오지 못했어요.</p>}
      {status === 'READY' && stats.completedCount === 0 && <p className="r4-history-line">{PROFILE_COPY.historyEmpty}</p>}

      {status === 'READY' && stats.completedCount > 0 && (
        <>
          <ul className="r4-history-stats">
            <li>
              마친 여행 {stats.completedCount}번
              {/* 실제 모드에서 상세(JRN-02)를 못 읽으면 일정 길이를 몰라요 → 괄호를 빼요 */}
              {stats.durationCounts.length > 0 && ` (${countsText(stats.durationCounts)})`}
            </li>
            <li>다녀온 곳: {countsText(stats.regionCounts)}</li>
            {stats.avgVisited != null && <li>여행마다 평균 {stats.avgVisited}곳 방문</li>}
            {stats.transportCounts.length > 0 && <li>이동: {countsText(stats.transportCounts)}</li>}
            <li className="r4-history-pending">{PROFILE_COPY.walkPending}</li>
          </ul>
          <ul className="r4-history-list">
            {completed.map((journey) => (
              <li key={journey.journeyId}>
                <button type="button" className="r4-history-link" onClick={() => onOpenJourney(journey)}>
                  <span>
                    <strong>{regionText(journey.region)}</strong>
                    <span>{dateText(journey)}</span>
                  </span>
                  <span className="r4-history-go">{journey.hasStory ? '여행기 보기' : '기록 보기'} ›</span>
                </button>
              </li>
            ))}
          </ul>
        </>
      )}
    </section>
  )
}

export default PastJourneySummary
