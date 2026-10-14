import { useState } from 'react'
import { Navigate, useLocation, useNavigate } from 'react-router'

import Header from '../components/common/Header.jsx'
import Chip from '../components/common/Chip.jsx'
import Button from '../components/common/Button.jsx'

import { toSessionRequest } from './discover/useTripConditions.js'
import { TRANSPORT_OPTIONS } from './discover/discoverOptions.js'
import { useRefineInput, toExtractRequest } from './refine/useRefineInput.js'
import {
  QUICK_ANSWER_OPTIONS,
  WALK_LEVEL_SUMMARY,
  FREE_TEXT_PLACEHOLDER,
} from './refine/refineOptions.js'

import './RefinePage.css'

/*
  D-4 반달이 대화형 보완 입력 (Figma node 3:745)

  D-3에서 넘어온 값: location.state = { conditions } (useTripConditions의 conditions 그대로)
  D-4 입력값(빠른 답변·자유 텍스트·추가 요청 없음)은 useRefineInput 훅에서 관리해요.

  이미지(나중에 public/images/d4/ 에 넣으면 바로 보여요)
  - 자연 배경: /images/d4/header-nature.jpg  → 없으면 초록 그라데이션
  - 반달이:    /images/d4/bandali-conversation.png → 없으면 빈 동그라미 자리
*/
const IMAGES = {
  background: '/images/d4/header-nature.jpg',
  bandali: '/images/d4/bandali-conversation.png',
}

function hideOnError(event) {
  event.currentTarget.style.display = 'none'
}

// 조건 요약 칩: 동반자 · 이동수단 · 보행량 (Figma 순서)
function getSummaryLabels(conditions) {
  const transport = TRANSPORT_OPTIONS.find((option) => option.value === conditions.transport)

  return [
    conditions.companion,
    transport?.label,
    WALK_LEVEL_SUMMARY[conditions.walkLevel],
  ].filter(Boolean)
}

function RefinePage() {
  const navigate = useNavigate()
  const location = useLocation()
  const conditions = location.state?.conditions ?? null

  const {
    quickAnswers,
    userText,
    noExtraRequest,
    toggleQuickAnswer,
    setUserText,
    toggleNoExtraRequest,
  } = useRefineInput()

  // TODO: 임시 확인용. Journey API 연결 후 지워요.
  const [previewRequest, setPreviewRequest] = useState(null)

  // D-3를 거치지 않고 주소로 바로 들어오면 조건이 없어서 D-3로 돌려보내요.
  if (!conditions) {
    return <Navigate to="/discover" replace />
  }

  const handleCreateJourney = () => {
    const request = {
      // D-3 값 (SES-01로 보낼 예정)
      session: toSessionRequest(conditions),
      // D-4 값 (SES-02로 보낼 예정)
      extract: toExtractRequest({
        sessionId: null,
        themeId: conditions.themeId,
        quickAnswers,
        userText,
        noExtraRequest,
      }),
    }

    // TODO: 실제 흐름
    //   1) SES-01 POST /api/v1/sessions          → sessionId 받기 (D-3 다음 단계에서 할 수도 있음)
    //   2) SES-02 POST /api/v1/sessions/extract  → 빠른 답변·자유 텍스트 반영 (추가 요청 없음이면 생략 가능)
    //   3) JRN-01 POST /api/v1/journeys { sessionId } → 응답 journeyId로 B-1 이동
    // B-1(/journey)은 아직 자리표시 화면이라 지금은 이동하지 않고 보낼 값만 확인해요.
    console.info('[D-4] Journey 만들기 요청 예정 값', request)
    setPreviewRequest(request)
  }

  const summaryLabels = getSummaryLabels(conditions)

  return (
    <div className="d4-page">
      <Header title="추가 요청" onBack={() => navigate(-1)} />

      <section className="d4-hero">
        <img
          className="d4-hero-background"
          src={IMAGES.background}
          alt=""
          onError={hideOnError}
        />

        {summaryLabels.length > 0 && (
          <ul className="d4-summary" aria-label="지금까지 입력한 조건">
            {summaryLabels.map((label) => (
              <li key={label} className="d4-summary-chip">
                ✓ {label}
              </li>
            ))}
          </ul>
        )}

        <div className="d4-bandali-row">
          <div className="d4-bubble">
            <span className="d4-bubble-name">반달이</span>
            <p className="d4-bubble-message">여행에 대해 조금 더 알려주세요!</p>
          </div>

          <div className="d4-bandali" aria-hidden="true">
            <img src={IMAGES.bandali} alt="" onError={hideOnError} />
          </div>
        </div>
      </section>

      <main className="d4-content">
        {/* '추가 요청 없음'이 켜지면 안의 입력칸·칩이 한꺼번에 잠겨요. */}
        <fieldset className="d4-inputs" disabled={noExtraRequest}>
          <label className="d4-free-text">
            <textarea
              value={userText}
              placeholder={FREE_TEXT_PLACEHOLDER}
              onChange={(event) => setUserText(event.target.value)}
              rows={3}
            />
            <span className="d4-free-text-caption">자유 텍스트 입력</span>
          </label>

          <div className="d4-quick">
            <span className="d4-quick-title">빠른 답변</span>
            <div className="d4-quick-chips">
              {QUICK_ANSWER_OPTIONS.map((option) => (
                <Chip
                  key={option.value}
                  selected={quickAnswers.includes(option.value)}
                  onClick={() => toggleQuickAnswer(option.value)}
                >
                  {option.label}
                </Chip>
              ))}
            </div>
          </div>
        </fieldset>

        <p className="d4-note">
          선택한 취향은 이번 여행에 반영되고, 반복 선호는 다음 여행 기본값에 누적됩니다.
        </p>

        <div className="d4-toggle-row">
          <span className="d4-toggle-label" id="d4-no-extra-label">추가 요청 없음</span>
          <button
            type="button"
            role="switch"
            aria-checked={noExtraRequest}
            aria-labelledby="d4-no-extra-label"
            className={`d4-toggle ${noExtraRequest ? 'on' : ''}`}
            onClick={toggleNoExtraRequest}
          >
            <span className="d4-toggle-knob" />
          </button>
        </div>

        {previewRequest && (
          <div className="d4-preview">
            <strong>임시 확인용 · 보낼 값</strong>
            <pre>{JSON.stringify(previewRequest, null, 2)}</pre>
          </div>
        )}
      </main>

      {/* 화면 아래에 붙어 있어서 내용이 길어도 버튼이 가려지지 않아요. */}
      <footer className="d4-action">
        <p className="d4-action-hint">추가 입력은 선택사항입니다.</p>
        <Button onClick={handleCreateJourney}>Journey 만들기</Button>
      </footer>
    </div>
  )
}

export default RefinePage
