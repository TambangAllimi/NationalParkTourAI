import { useRef, useState } from 'react'

import { confirmReplan, requestReplanProposal } from '../../../api/journeyReplanApi.js'
import { useReplanDraft } from './useReplanDraft.js'

/*
  M-1 → M-3 → M-4 재계획 흐름 상태 (한곳에서만 관리해요)

  step       null(닫힘) | 'REQUEST'(M-3 입력 시트) | 'COMPARE'(M-4 비교 시트)
  draft      M-3 입력값 (useReplanDraft) — '다시 요청'해도 남아 있어요
  request    M-3 '변경안 확인' 상태 { status: 'idle' | 'submitting' | 'error', error }
  proposal   M-4에서 보는 변경안 (EDT-05 응답 + 보낸 request). 적용 전에는 Journey와 따로 있어요
  apply      M-4 '변경안 적용' 상태 { status: 'idle' | 'applying' | 'error', error }

  Journey(activeJourney)는 여기 없어요. M-1 화면이 갖고 있고,
  적용에 성공했을 때만 onApplied(새 Journey)로 M-1에 알려요. 완료 목록(completedKeys)은 건드리지 않아요.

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

export function useReplanFlow({ journeyId, requestScenario, applyScenario, onApplied }) {
  const draft = useReplanDraft()
  const [step, setStep] = useState(null)
  const [request, setRequest] = useState(IDLE)
  const [proposal, setProposal] = useState(null)
  const [apply, setApply] = useState(IDLE)
  // 시트를 닫거나 다시 요청한 뒤 늦게 도착한 응답은 버리려고 요청 번호를 둬요.
  const runRef = useRef(0)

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
    if (!draft.hasInput || request.status === 'submitting') return
    const run = ++runRef.current
    const body = draft.buildRequest()
    setRequest({ status: 'submitting', error: '' })
    try {
      const data = await requestReplanProposal(journeyId, body, {
        scenario: requestScenario,
        mockContext,
      })
      if (run !== runRef.current) return
      setProposal({ ...data, request: body })
      setApply(IDLE)
      setRequest(IDLE)
      setStep(REPLAN_STEP.COMPARE)
    } catch {
      if (run !== runRef.current) return
      // 입력값은 그대로 두고 상태만 바꿔요.
      setRequest({ status: 'error', error: '변경안을 만들지 못했어요. 잠시 후 다시 시도해 주세요.' })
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
    if (!proposal || apply.status === 'applying') return
    const run = ++runRef.current
    setApply({ status: 'applying', error: '' })
    try {
      // 설계서: EDT-06은 EDT-05와 같은 입력으로 보내요. (TODO: 최종 필드 백엔드 확인)
      const journey = await confirmReplan(journeyId, proposal.request, {
        scenario: applyScenario,
        mockJourney: proposal.proposedJourney,
      })
      if (run !== runRef.current) return
      onApplied(journey)
      setStep(null)
      setProposal(null)
      setRequest(IDLE)
      setApply(IDLE)
      draft.reset()
    } catch {
      if (run !== runRef.current) return
      // 실패하면 Journey·변경안·입력 모두 그대로. M-4에 남아서 다시 시도하거나 다시 요청할 수 있어요.
      setApply({
        status: 'error',
        error: '변경안을 적용하지 못했어요. 지금 일정은 그대로예요. 다시 시도하거나 다시 요청해 주세요.',
      })
    }
  }

  return { step, draft, request, proposal, apply, open, cancel, submitRequest, requestAgain, applyProposal }
}
