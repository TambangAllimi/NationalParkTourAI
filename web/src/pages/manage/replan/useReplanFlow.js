import { useRef, useState } from 'react'

import { USE_MOCK_API, getErrorMessage } from '../../../api/apiClient.js'
import { confirmReplan, requestReplanProposal } from '../../../api/journeyReplanApi.js'
import { captureReplanContext } from './replanLocation.js'
import { useReplanDraft } from './useReplanDraft.js'

/*
  M-1 → M-3 → M-4 재계획 흐름 상태 (한곳에서만 관리해요)

  step       null(닫힘) | 'REQUEST'(M-3 입력 시트) | 'COMPARE'(M-4 비교 시트)
  draft      M-3 입력값 (useReplanDraft) — '다시 요청'해도 남아 있어요
  request    M-3 '변경안 확인' 상태 { status: 'idle' | 'submitting' | 'error', error }
  proposal   M-4에서 보는 변경안 (EDT-05 응답 + 보낸 request). 적용 전에는 Journey와 따로 있어요
  apply      M-4 '변경안 적용' 상태 { status: 'idle' | 'applying' | 'error' | 'conflict', error }
             conflict = 409 (다른 요청이 먼저 일정을 바꿨거나 종료된 여행). 이 변경안은 다시 적용할 수 없어요.

  Journey(activeJourney)는 여기 없어요. M-1 화면이 갖고 있고,
  적용에 성공했을 때만 onApplied(새 Journey)로 M-1에 알려요. 완료 목록(completedKeys)은 건드리지 않아요.

  실제 모드 (VITE_USE_MSW=false)
  - '변경안 확인': 브라우저 위치 + 오프셋 있는 현재 시각을 붙여 EDT-05를 불러요.
      위치 권한 거부·조회 실패 → M-3에 안내, 입력 유지. 서버 400(날짜·시각·후보 부족 등)은 서버 문구 그대로.
  - '변경안 적용': EDT-06 body = EDT-05 응답 reasonCodes + 처음 보낸 사용자 reasonText
      + 제안 때와 같은 currentTime·currentLat·currentLng (서버는 제안을 보관하지 않고 같은 입력으로 다시 계산해요)
  - onApplyStart / onApplyEnd: M-1이 적용 중 주기 갱신을 멈췄다가 다시 켜는 데 써요.
  - onApplyError(error): 409면 M-1이 일정을 다시 불러와요.

  흐름
  - 취소(M-3·M-4)  : 변경안 버림 + 입력도 비움 → M-1 그대로
  - 다시 요청(M-4) : 변경안만 버림 → 입력이 남은 M-3로
  - 변경안 적용(M-4): 성공 → onApplied 후 흐름 끝 / 실패 → M-4 그대로(변경안·입력 유지, 다시 시도 가능)
*/
export const REPLAN_STEP = {
  REQUEST: 'REQUEST',
  COMPARE: 'COMPARE',
}

const IDLE = { status: 'idle', error: '' }
const REQUEST_FAILED = '변경안을 만들지 못했어요. 잠시 후 다시 시도해 주세요.'
const APPLY_FAILED = '변경안을 적용하지 못했어요.'
const KEEP_NOTE = '지금 일정은 그대로예요. 다시 시도하거나 다시 요청해 주세요.'
const CONFLICT_NOTE = "일정을 다시 불러왔어요. '다시 요청'으로 새 변경안을 받아 주세요."

/*
  EDT-06 body (실제 모드)
  - reasonCodes: EDT-05가 돌려준 코드 (자유 텍스트만 보냈어도 서버가 해석한 코드가 와요).
                 응답에 없으면 처음 보낸 코드
  - reasonText: 처음 보낸 사용자 자유 텍스트 (서버가 만든 변경 이유 문장이 아니에요)
  - currentTime·currentLat·currentLng: 제안 때 값 그대로
*/
export function buildConfirmRequest(proposal) {
  const sent = proposal.request
  return {
    reasonCodes: proposal.reasonCodes?.length ? proposal.reasonCodes : sent.reasonCodes,
    reasonText: sent.reasonText ?? null,
    targetItemId: null,
    currentTime: sent.currentTime,
    currentLat: sent.currentLat,
    currentLng: sent.currentLng,
  }
}

export function useReplanFlow({
  journeyId,
  requestScenario,
  applyScenario,
  onApplied,
  onApplyStart,
  onApplyEnd,
  onApplyError,
}) {
  const draft = useReplanDraft()
  const [step, setStep] = useState(null)
  const [request, setRequest] = useState(IDLE)
  const [proposal, setProposal] = useState(null)
  const [apply, setApply] = useState(IDLE)
  // 시트를 닫거나 다시 요청한 뒤 늦게 도착한 응답은 버리려고 요청 번호를 둬요.
  const runRef = useRef(0)
  // 같은 순간 연타를 막는 표시 (state는 다음 그리기 전까지 바뀌지 않아서 ref로 막아요)
  const submittingRef = useRef(false)
  const applyingRef = useRef(false)

  const open = () => {
    setRequest(IDLE)
    setStep(REPLAN_STEP.REQUEST)
  }

  const cancel = () => {
    runRef.current += 1
    setStep(null)
    setProposal(null)
    setRequest(IDLE)
    setApply(IDLE)
    draft.reset()
  }

  // M-3 '변경안 확인' → 성공하면 M-4로
  // mockContext({ journey, lockedKeys })는 서버가 없어서 mock 변경안 계산에만 써요.
  const submitRequest = async (mockContext) => {
    if (!draft.hasInput || submittingRef.current) return
    submittingRef.current = true
    const run = ++runRef.current
    setRequest({ status: 'submitting', error: '' })
    try {
      let body = draft.buildRequest()
      if (!USE_MOCK_API) {
        // 위치를 못 받으면 여기서 멈춰요(서버는 부르지 않아요).
        body = { ...body, ...(await captureReplanContext()) }
      }
      const data = await requestReplanProposal(journeyId, body, {
        scenario: requestScenario,
        mockContext,
      })
      if (run !== runRef.current) return
      setProposal({ ...data, request: body })
      setApply(IDLE)
      setRequest(IDLE)
      setStep(REPLAN_STEP.COMPARE)
    } catch (error) {
      if (run !== runRef.current) return
      // 입력값은 그대로 두고 상태만 바꿔요. 위치 안내·서버 400 문구는 그대로 보여줘요.
      const message =
        error?.name === 'ReplanLocationError' ? error.message : getErrorMessage(error, REQUEST_FAILED)
      setRequest({ status: 'error', error: message })
    } finally {
      submittingRef.current = false
    }
  }

  // M-4 '다시 요청' → 변경안만 버리고 입력이 남은 M-3로
  const requestAgain = () => {
    runRef.current += 1
    setProposal(null)
    setApply(IDLE)
    setRequest(IDLE)
    setStep(REPLAN_STEP.REQUEST)
  }

  // M-4 '변경안 적용'
  const applyProposal = async () => {
    if (!proposal || applyingRef.current || apply.status === 'conflict') return
    applyingRef.current = true
    const run = ++runRef.current
    setApply({ status: 'applying', error: '' })
    onApplyStart?.()
    try {
      const body = USE_MOCK_API ? proposal.request : buildConfirmRequest(proposal)
      const journey = await confirmReplan(journeyId, body, {
        scenario: applyScenario,
        mockJourney: proposal.proposedJourney,
      })
      if (run !== runRef.current) return
      setStep(null)
      setProposal(null)
      setRequest(IDLE)
      setApply(IDLE)
      draft.reset()
      onApplied(journey)
    } catch (error) {
      if (run !== runRef.current) return
      if (error?.status === 409) {
        // 서버 일정이 이미 바뀌었거나 종료됐어요. 이 변경안은 다시 적용하지 않고 새로 요청하게 해요.
        setApply({ status: 'conflict', error: `${getErrorMessage(error, APPLY_FAILED)} ${CONFLICT_NOTE}` })
      } else {
        // 실패하면 Journey·변경안·입력 모두 그대로. M-4에 남아서 다시 시도하거나 다시 요청할 수 있어요.
        setApply({ status: 'error', error: `${getErrorMessage(error, APPLY_FAILED)} ${KEEP_NOTE}` })
      }
      onApplyError?.(error)
    } finally {
      applyingRef.current = false
      onApplyEnd?.()
    }
  }

  return { step, draft, request, proposal, apply, open, cancel, submitRequest, requestAgain, applyProposal }
}
