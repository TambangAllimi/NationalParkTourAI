import { formatTime } from '../journey/journeyRoute.js'
import { countLinkedPhotos } from './recordHelpers.js'

/*
  일정 돌아보기 (실제 방문 시간순)
  - M-1에서 완료한 장소만 보여줘요. 계획만 있고 완료하지 않은 장소·출발지·귀가는 빼요.
  - 현재 Journey(activeJourney) 기준이라 M-4 재계획을 적용했다면 바뀐 일정으로 보여요.
  - 시각은 일정 시각이에요. TODO: 실제 완료 시각 기록(EDT-04 완료 시각 등)이 생기면 그 값으로 바꿔요.
*/
function VisitReview({ visitedStops, resolvedPhotos }) {
  return (
    <section className="r1-section" aria-labelledby="r1-visit-title">
      <h2 id="r1-visit-title" className="r1-section-title">
        <span aria-hidden="true">🕒</span> 일정 돌아보기 (실제 방문 시간순)
      </h2>

      {visitedStops.length === 0 ? (
        <p className="r1-empty">아직 완료한 장소가 없어요. 여행 진행 화면에서 완료 체크한 장소만 여기에 보여요.</p>
      ) : (
        <ol className="r1-visit-list">
          {visitedStops.map((stop) => {
            const count = countLinkedPhotos(resolvedPhotos, stop.item.itemId)
            return (
              <li key={stop.key} className="r1-visit">
                <span className="r1-visit-dot" aria-hidden="true" />
                <div className="r1-visit-body">
                  <strong className="r1-visit-name">
                    {formatTime(stop.time)} · {stop.name}
                  </strong>
                  <span className="r1-visit-sub">
                    완료 · {count > 0 ? `사진 ${count}장 연결됨` : '연결된 사진 없음'}
                  </span>
                </div>
              </li>
            )
          })}
        </ol>
      )}
      <p className="r1-note">시각은 일정 기준이에요.</p>
    </section>
  )
}

export default VisitReview
