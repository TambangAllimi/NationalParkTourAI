import { useEffect, useState } from 'react'
import { Navigate, useLocation, useNavigate } from 'react-router'

import Header from '../components/common/Header.jsx'
import Chip from '../components/common/Chip.jsx'
import Button from '../components/common/Button.jsx'

import { getErrorMessage } from '../api/apiClient.js'
import { refineSession } from '../api/sessionApi.js'
import { hasExtraRequest, toExtractRequest } from '../api/sessionAdapters.js'
import { createJourney } from '../api/journeyApi.js'
import { getThemeDetail } from '../api/themeApi.js'
import { TRANSPORT_OPTIONS } from './discover/discoverOptions.js'
import { useRefineInput } from './refine/useRefineInput.js'
import {
  QUICK_ANSWER_OPTIONS,
  WALK_LEVEL_SUMMARY,
  FREE_TEXT_PLACEHOLDER,
  quickAnswerLabels,
} from './refine/refineOptions.js'

import './RefinePage.css'

/*
  D-4 반달이 대화형 보완 입력 (Figma node 3:745)

  D-3에서 넘어온 값: location.state = { conditions, sessionId }
    - conditions: useTripConditions의 conditions 그대로 (조건 요약 칩용)
    - sessionId: SES-01 응답 id
  D-4 입력값(빠른 답변·자유 텍스트·추가 요청 없음)은 useRefineInput 훅에서 관리해요.

  'Journey 만들기' (mock/실제 전환은 api 파일 안에서)
    추가 요청 있음: SES-02 POST /api/v1/sessions/extract → JRN-01 POST /api/v1/journeys
    추가 요청 없음: JRN-01만
    → B-1로 JRN-01 응답의 journeyId를 넘겨요.

  이미지
  - 상단 배경: D-1/D-1a에서 고른 테마(conditions.themeId)의 이미지
               (THM-02 응답의 imageUrl) → 이미지가 있는 테마만 사진 + 반투명 overlay, 없으면 초록 그라데이션
  - 반달이:    /images/characters/bandali/conversation.png → 없으면 빈 동그라미 자리
               (캐릭터 이미지는 public/images/characters/bandali/ 에 모아요)
*/
const IMAGES = {
  bandali: '/images/characters/bandali/conversation.png',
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
  const sessionId = location.state?.sessionId ?? null

  const {
    quickAnswers,
    userText,
    noExtraRequest,
    toggleQuickAnswer,
    setUserText,
    toggleNoExtraRequest,
  } = useRefineInput()

  const [isSubmitting, setIsSubmitting] = useState(false)
  const [submitError, setSubmitError] = useState('')

  // 상단 배경 사진은 테마 상세(THM-02)의 imageUrl이에요. 못 불러와도 초록 배경으로 그냥 보여줘요.
  const themeId = conditions?.themeId ?? null
  const [heroResult, setHeroResult] = useState({ themeId: null, imageUrl: null })

  useEffect(() => {
    if (!themeId) return

    const controller = new AbortController()
    getThemeDetail(themeId, { signal: controller.signal })
      .then((theme) => setHeroResult({ themeId, imageUrl: theme.imageUrl }))
      .catch(() => {})

    return () => controller.abort()
  }, [themeId])

  // D-3를 거치지 않고 주소로 바로 들어오면 조건·sessionId가 없어서 D-3로 돌려보내요.
  if (!conditions || !sessionId) {
    return <Navigate to="/discover" replace />
  }

  const handleCreateJourney = async () => {
    if (isSubmitting) return

    const extract = toExtractRequest({ sessionId, quickAnswers, userText, noExtraRequest })

    setIsSubmitting(true)
    setSubmitError('')
    try {
      // 추가 요청이 없으면 SES-02를 건너뛰어요 (SKIP_TODAY를 보내지 않아요)
      if (hasExtraRequest(extract)) {
        await refineSession(extract)
      }
      const journey = await createJourney(sessionId, { durationType: conditions.durationType })

      navigate('/journey', {
        state: {
          journeyId: journey.journeyId,
          conditions,
          // B-1·M-2 조건 요약 칩은 지금처럼 화면 글자를 받아요 (서버 코드값 아님)
          quickAnswers: quickAnswerLabels(extract.quickAnswers),
        },
      })
    } catch (error) {
      // 서버 업무 오류(예: 후보 장소 없음)는 서버 문구, 연결 실패는 연결 문구, 그 밖은 공통 문구
      setSubmitError(getErrorMessage(error, 'Journey를 만들지 못했어요. 잠시 후 다시 시도해 주세요.'))
      setIsSubmitting(false)
    }
  }

  const summaryLabels = getSummaryLabels(conditions)
  const heroImage = heroResult.themeId === themeId ? heroResult.imageUrl : null

  return (
    <div className="d4-page">
      <Header title="추가 요청" onBack={() => navigate(-1)} />

      <section className="d4-hero">
        {heroImage && (
          <>
            <img
              className="d4-hero-background"
              src={heroImage}
              alt=""
              onError={hideOnError}
            />
            {/* 칩·말풍선이 사진 위에서도 잘 읽히도록 초록빛 반투명 막을 깔아요 */}
            <div className="d4-hero-overlay" aria-hidden="true" />
          </>
        )}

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
            <p className="d4-bubble-message bandali-speech">여행에 대해 조금 더 알려주세요!</p>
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

      </main>

      {/* 화면 아래에 붙어 있어서 내용이 길어도 버튼이 가려지지 않아요. */}
      <footer className="d4-action">
        {submitError && (
          <p className="d4-submit-error" role="alert">
            {submitError}
          </p>
        )}
        <p className="d4-action-hint">추가 입력은 선택사항입니다.</p>
        <Button onClick={handleCreateJourney} disabled={isSubmitting}>
          {isSubmitting ? 'Journey를 만드는 중이에요' : 'Journey 만들기'}
        </Button>
      </footer>
    </div>
  )
}

export default RefinePage
