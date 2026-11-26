import { useState } from 'react'
import { Navigate, useLocation, useNavigate } from 'react-router'

import Header from '../components/common/Header.jsx'
import Chip from '../components/common/Chip.jsx'
import Button from '../components/common/Button.jsx'

import { getErrorMessage } from '../api/apiClient.js'
import { refineSession } from '../api/sessionApi.js'
import { hasExtraRequest, toExtractRequest, toSessionRequest } from '../api/sessionAdapters.js'
import { createJourney } from '../api/journeyApi.js'
import { TRANSPORT_OPTIONS } from './discover/discoverOptions.js'
import { useRefineInput } from './refine/useRefineInput.js'
import RefineConfirmCard from './refine/RefineConfirmCard.jsx'
import { extractRequestKey, restoreDiscoverConditions } from './refine/refineConfirm.js'
import { setDiscoverReturn } from './refine/discoverReturn.js'
import { journeyUrl } from './journey/journeyLocation.js'
import {
  QUICK_ANSWER_OPTIONS,
  WALK_LEVEL_SUMMARY,
  FREE_TEXT_PLACEHOLDER,
  quickAnswerLabels,
} from './refine/refineOptions.js'

import './RefinePage.css'

/*
  D-4 반달이 대화형 보완 입력 (Figma node 3:745)

  D-3에서 넘어온 값: location.state = { conditions, sessionId, refineInput? }
    - conditions: useTripConditions의 conditions 그대로 (조건 요약 칩용)
    - sessionId: SES-01 응답 id
    - refineInput: '기본 조건 수정'으로 D-3에 갔다 오면 그때 D-4 입력값 (없으면 빈 입력)
  D-4 입력값(빠른 답변·자유 텍스트·추가 요청 없음)은 useRefineInput 훅에서 관리해요.

  두 단계 (2026-11-23): 조건 해석과 Journey 생성을 나눠요.
    1) 입력 단계 '조건 확인하기'
       추가 요청 있음: SES-02 POST /api/v1/sessions/extract → 서버가 최종 반영한 조건(응답)을 확인 단계에 보여줘요.
                       extractionFailed=true면 확인 단계로 가지 않고 실패를 알려요 (입력값은 그대로).
       추가 요청 없음: SES-02를 부르지 않고, 지금 조건(마지막 SES-02 응답 또는 D-3 값)을 보여줘요.
       입력이 지난번 확인 때와 같으면 SES-02를 다시 부르지 않고 그 결과를 다시 보여줘요.
    2) 확인 단계 '이 조건으로 Journey 만들기': JRN-01 POST /api/v1/journeys만 불러요 (SES-02 다시 안 불러요).
       → B-1로 JRN-01 응답의 journeyId와 sessionId를 주소(query)와 state로 넘겨요.
         (주소에 있어야 B-1 새로고침 · 주소 직접 입력에서도 같은 여행 · 조건을 다시 읽어요)
    '추가 요청 수정': 입력값을 그대로 두고 입력 단계로. 입력을 바꾸면 다시 확인해야 만들 수 있어요.
    '기본 조건 수정': D-3로 돌아가요(navigate(-1)). D-3에서 '다음 단계'를 누르면 SES-01로 새 세션이 생기고,
                     D-4는 그 새 sessionId로 다시 시작해요. D-4 입력값은 들고 가서 다시 채워 둬요.
    SES-02는 조건을 서버에 저장하는 요청이라, 입력 단계로 돌아가도 저장이 취소되지는 않아요.

  이미지
  - 상단 배경: D-1/D-1a에서 고른 테마(conditions.themeId)의 이미지
               (D-3가 받아 둔 테마 사진 conditions.themeImageUrl) → 이미지가 있는 테마만 사진 + 반투명 overlay, 없으면 초록 그라데이션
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

const EXTRACTION_FAILED_MESSAGE =
  '자유 입력 문장을 해석하지 못했어요. 문장을 고쳐서 다시 확인하거나, 그대로 다시 시도해 주세요. (고른 빠른 답변은 저장됐어요)'

const STEP = {
  INPUT: 'input',
  CONFIRM: 'confirm',
}

// 서버 응답에서 화면에 필요 없는 extractionFailed만 빼요.
function toCondition(response) {
  const condition = { ...response }
  delete condition.extractionFailed
  return condition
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
  } = useRefineInput(location.state?.refineInput)

  const [step, setStep] = useState(STEP.INPUT)
  // 확인한 결과 { condition, extract, key, sentRequest }. 입력이 바뀌면 key가 달라져서 다시 확인해야 해요.
  const [confirmed, setConfirmed] = useState(null)
  // 이 세션에 마지막으로 받은 SES-02 응답 조건 (서버에 저장된 값)
  const [savedCondition, setSavedCondition] = useState(null)
  // null | 'extract'(조건 확인 중) | 'create'(Journey 만드는 중)
  const [pending, setPending] = useState(null)
  const [inputError, setInputError] = useState('')
  const [createError, setCreateError] = useState('')

  // D-3를 거치지 않고 주소로 바로 들어오면 조건·sessionId가 없어서 D-3로 돌려보내요.
  if (!conditions || !sessionId) {
    return <Navigate to="/discover" replace />
  }

  const showConfirm = (result) => {
    setConfirmed(result)
    setCreateError('')
    setStep(STEP.CONFIRM)
  }

  const handleCheckConditions = async () => {
    if (pending) return

    const extract = toExtractRequest({ sessionId, quickAnswers, userText, noExtraRequest })
    const key = extractRequestKey(extract)
    setInputError('')

    // 지난번 확인과 입력이 같으면 다시 저장하지 않아요.
    if (confirmed?.key === key) {
      showConfirm(confirmed)
      return
    }

    // 추가 요청이 없으면 SES-02를 건너뛰어요 (SKIP_TODAY를 보내지 않아요)
    if (!hasExtraRequest(extract)) {
      const condition = savedCondition ?? { ...toSessionRequest(conditions), sessionId }
      showConfirm({ condition, extract, key, sentRequest: false })
      return
    }

    setPending('extract')
    try {
      const response = await refineSession(extract)
      const condition = toCondition(response)
      setSavedCondition(condition)
      if (response.extractionFailed) {
        setConfirmed(null)
        setInputError(EXTRACTION_FAILED_MESSAGE)
        return
      }
      showConfirm({ condition, extract, key, sentRequest: true })
    } catch (error) {
      setInputError(getErrorMessage(error, '조건을 확인하지 못했어요. 잠시 후 다시 시도해 주세요.'))
    } finally {
      setPending(null)
    }
  }

  const handleCreateJourney = async () => {
    if (pending || !confirmed) return

    setPending('create')
    setCreateError('')
    try {
      const journey = await createJourney(sessionId, { durationType: conditions.durationType })

      navigate(journeyUrl('/journey', { journeyId: journey.journeyId, sessionId }), {
        state: {
          journeyId: journey.journeyId,
          sessionId,
          // 아래 화면 값은 mock 모드 조건 요약에만 써요. 실제 모드 B-1은 서버(SES-03)에서 다시 읽어요.
          conditions,
          // B-1·M-2 조건 요약 칩은 지금처럼 화면 글자를 받아요 (서버 코드값 아님)
          quickAnswers: quickAnswerLabels(confirmed.extract.quickAnswers),
        },
      })
    } catch (error) {
      // 서버 업무 오류(예: 후보 장소 없음)는 서버 문구, 연결 실패는 연결 문구, 그 밖은 공통 문구
      // 확인한 조건은 그대로 두고 다시 누를 수 있어요.
      setCreateError(getErrorMessage(error, 'Journey를 만들지 못했어요. 잠시 후 다시 시도해 주세요.'))
      setPending(null)
    }
  }

  const handleEditRequest = () => {
    if (pending) return
    setCreateError('')
    setStep(STEP.INPUT)
  }

  const handleEditBase = () => {
    if (pending) return
    setDiscoverReturn({
      conditions: restoreDiscoverConditions(conditions, confirmed?.condition ?? savedCondition),
      refineInput: { quickAnswers, userText, noExtraRequest },
    })
    navigate(-1)
  }

  const isConfirmStep = step === STEP.CONFIRM && confirmed !== null
  const summaryLabels = getSummaryLabels(conditions)
  // 실제 모드: D-3(DiscoverPage)가 테마 상세에서 받아 둔 사진(themeImageUrl). 없으면 초록 그라데이션
  const heroImage = conditions.themeImageUrl ?? null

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

      {isConfirmStep ? (
        <main className="d4-content">
          <RefineConfirmCard condition={confirmed.condition} sentRequest={confirmed.sentRequest} />
        </main>
      ) : (
        <main className="d4-content">
          {/* '추가 요청 없음'이 켜지거나 조건을 확인하는 중이면 안의 입력칸·칩이 한꺼번에 잠겨요. */}
          <fieldset className="d4-inputs" disabled={noExtraRequest || pending !== null}>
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
              disabled={pending !== null}
            >
              <span className="d4-toggle-knob" />
            </button>
          </div>

          {savedCondition && (
            <p className="d4-note">
              앞에서 확인한 추가 요청은 이미 여행 조건에 저장됐어요. 다시 확인하면 저장된 조건에 더해서 반영돼요.
            </p>
          )}
        </main>
      )}

      {/* 화면 아래에 붙어 있어서 내용이 길어도 버튼이 가려지지 않아요. */}
      <footer className="d4-action">
        {isConfirmStep ? (
          <>
            {createError && (
              <p className="d4-submit-error" role="alert">
                {createError}
              </p>
            )}
            <Button onClick={handleCreateJourney} disabled={pending !== null}>
              {pending === 'create' ? 'Journey를 만드는 중이에요' : '이 조건으로 Journey 만들기'}
            </Button>
            <div className="d4-confirm-edit">
              <Button variant="secondary" onClick={handleEditRequest} disabled={pending !== null}>
                추가 요청 수정
              </Button>
              <Button variant="secondary" onClick={handleEditBase} disabled={pending !== null}>
                기본 조건 수정
              </Button>
            </div>
          </>
        ) : (
          <>
            {inputError && (
              <p className="d4-submit-error" role="alert">
                {inputError}
              </p>
            )}
            <p className="d4-action-hint">추가 입력은 선택사항입니다.</p>
            <Button onClick={handleCheckConditions} disabled={pending !== null}>
              {pending === 'extract' ? '조건을 확인하는 중이에요' : '조건 확인하기'}
            </Button>
          </>
        )}
      </footer>
    </div>
  )
}

export default RefinePage
