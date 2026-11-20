import { getErrorMessage } from '../../api/apiClient.js'

/*
  B-1 · M-2 일정 조회 실패 안내
  - 어떤 여행인지 모를 때(journeyId 없음): 내 여행 목록으로 가는 버튼
  - 그 밖(연결 실패 · 서버 오류 · 권한 없음): 오류 문구 + 다시 시도
*/
function JourneyLoadError({ error, onRetry, onGoList }) {
  const missingId = error?.code === 'JOURNEY_ID_REQUIRED'
  const message = missingId
    ? '어떤 여행인지 확인하지 못했어요. 내 여행에서 다시 골라 주세요.'
    : getErrorMessage(error, '일정을 불러오지 못했어요.')

  return (
    <div className="b1-status-box" role="alert">
      <p className="b1-status">{message}</p>
      {missingId
        ? onGoList && (
            <button type="button" className="b1-status-action" onClick={onGoList}>
              내 여행 보기
            </button>
          )
        : onRetry && (
            <button type="button" className="b1-status-action" onClick={onRetry}>
              다시 시도
            </button>
          )}
    </div>
  )
}

export default JourneyLoadError
