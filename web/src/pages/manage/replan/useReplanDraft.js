import { useState } from 'react'

import { REPLAN_REASON_OPTIONS } from './replanOptions.js'

/*
  M-3 재계획 요청 입력값 (draft)

  selectedReasons  고른 빠른 사유 code 목록 (여러 개 가능)
  reasonText       자유 텍스트

  M-4 '다시 요청'으로 M-3를 다시 열어도 입력이 남아 있어야 해서,
  이 hook은 시트 안이 아니라 useReplanFlow(→ M-1 화면)에서 불러요.
  요청 진행 상태(보내는 중·실패)는 useReplanFlow가 따로 가져요.
  비우는 때: M-3/M-4 '취소'로 흐름을 끝낼 때, 변경안 적용에 성공했을 때 (reset)
*/
export function useReplanDraft() {
  const [selectedReasons, setSelectedReasons] = useState([])
  const [reasonText, setReasonText] = useState('')

  // 공백만 적은 건 입력 없음으로 봐요.
  const trimmedText = reasonText.trim()
  const hasInput = selectedReasons.length > 0 || trimmedText.length > 0

  // 칩 누르기: 있으면 빼고, 없으면 더해요. (다른 칩 선택은 건드리지 않아요)
  const toggleReason = (code) => {
    setSelectedReasons((prev) =>
      prev.includes(code) ? prev.filter((item) => item !== code) : [...prev, code],
    )
  }

  const reset = () => {
    setSelectedReasons([])
    setReasonText('')
  }

  /*
    '변경안 확인' 요청 draft (설계서 EDT-05 ReplanRequestDto 모양)
    - reasonCodes: 칩 순서대로 정렬해서 보내요
    - reasonText: 비어 있으면 null
    - targetItemId: 특정 장소 지정(UNAVAILABLE)은 후순위라 null
    - currentTime / currentLat / currentLng: 재계획 기준 시각·위치
      TODO: 위치(Geolocation) 사용 여부 미정이라 지금은 null. 필드 이름은 백엔드 계약 확인 필요
  */
  const buildRequest = () => ({
    reasonCodes: REPLAN_REASON_OPTIONS.map((option) => option.code).filter((code) =>
      selectedReasons.includes(code),
    ),
    reasonText: trimmedText || null,
    targetItemId: null,
    currentTime: new Date().toISOString(),
    currentLat: null,
    currentLng: null,
  })

  return { selectedReasons, reasonText, setReasonText, toggleReason, hasInput, reset, buildRequest }
}
