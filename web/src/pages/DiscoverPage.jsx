import { useEffect, useState } from 'react'
import { useLocation, useNavigate } from 'react-router'

import Header from '../components/common/Header.jsx'
import Card from '../components/common/Card.jsx'
import Button from '../components/common/Button.jsx'
import { getErrorMessage } from '../api/apiClient.js'
import { getThemeDetail } from '../api/themeApi.js'
import { createSession } from '../api/sessionApi.js'
import { clearDiscoverReturn, peekDiscoverReturn } from './refine/discoverReturn.js'
import { toSessionRequest } from '../api/sessionAdapters.js'

import {
  PREFILL_STATUS,
  useTripConditions,
  getAvailableTimeError,
  getMissingTripFields,
} from './discover/useTripConditions.js'
import { PARK_LABELS } from './discover/discoverOptions.js'
import PurposeField from './discover/sections/PurposeField.jsx'
import { DateField, AvailableTimeField } from './discover/sections/ScheduleFields.jsx'
import { CompanionField, WalkLevelField } from './discover/sections/CompanionWalkFields.jsx'
import { DepartureField, TransportField } from './discover/sections/DepartureTransportFields.jsx'
import LodgingSection from './discover/sections/LodgingSection.jsx'

import './DiscoverPage.css'

/*
  D-3 여행 조건 입력 (Figma node 6:2 비단체_숙박 / 3:631 단체_당일)

  구조
  - 입력값은 전부 useTripConditions 훅 하나에서 관리해요.
  - 화면은 섹션 컴포넌트(discover/sections/)를 순서대로 늘어놓기만 해요.
    나중에 여러 Step으로 나눌 때는 이 파일에서 섹션 배치만 바꾸면 돼요.
  - 선택지 목록은 discover/discoverOptions.js에 있어요.

  D-1 / D-1a에서 넘어온 값: location.state = { themeId } 또는 { parkId }

  기본 취향: mock 모드는 임시 취향, 실제 모드는 USR-04 프리필 (useTripConditions · discover/prefillConditions.js)
    상단 안내 카드는 불러오기 상태(PREFILL_COPY)에 맞춰 바뀌어요.

  '다음 단계': SES-01 POST /api/v1/sessions (api/sessionApi.js, mock/실제는 api 안에서 전환)
    → D-4로 { conditions, sessionId } 를 넘겨요. 실패하면 D-3에 머물고 오류 문구를 보여줘요.
*/
// 상단 안내 카드 문구 (불러오기 상태별). NONE이면 카드를 보여주지 않아요.
const PREFILL_COPY = {
  [PREFILL_STATUS.LOADING]: {
    title: '저장한 취향을 불러오는 중이에요.',
    description: '먼저 골라도 괜찮아요. 고른 값은 그대로 둘게요.',
  },
  [PREFILL_STATUS.LOADED]: {
    title: '지난 여행에서 저장한 취향을 불러왔어요.',
    description: '이번 여행에 맞게 바꿀 수 있어요.',
  },
  [PREFILL_STATUS.EMPTY]: {
    title: '아직 저장한 취향이 없어요.',
    description: '이번 여행 조건을 직접 골라 주세요. 내 정보에서 취향을 저장하면 다음부터 미리 채워 드려요.',
  },
  [PREFILL_STATUS.ERROR]: {
    title: '저장한 취향을 불러오지 못했어요.',
    description: '아래 조건을 직접 입력해도 여행을 만들 수 있어요.',
  },
}

function DiscoverPage() {
  const navigate = useNavigate()
  const location = useLocation()
  const themeId = location.state?.themeId ?? null
  const parkId = location.state?.parkId ?? null
  // D-4 '기본 조건 수정'으로 돌아오면 D-4가 넘겨준 값(refine/discoverReturn.js)이 먼저예요.
  // 처음 그릴 때 한 번만 읽고, 아래 effect에서 비워요.
  const [returnedFromRefine] = useState(peekDiscoverReturn)
  useEffect(() => {
    clearDiscoverReturn()
  }, [])
  // D-4에서 뒤로 돌아오면 그때 입력값(conditions)이 이 화면 기록에 들어 있어요 (handleNext 참고)
  const restoredConditions = returnedFromRefine?.conditions ?? location.state?.conditions ?? null
  const restoredPrefillStatus = location.state?.prefillStatus ?? null
  // D-4 입력값(빠른 답변·자유 텍스트). D-4로 다시 갈 때 넘겨서 다시 채워요.
  const refineInput = returnedFromRefine?.refineInput ?? location.state?.refineInput ?? null

  const {
    conditions,
    prefillStatus,
    setField,
    setAccommodationNeeded,
  } = useTripConditions({ themeId, parkId, restoredConditions, restoredPrefillStatus })
  const prefillCopy = PREFILL_COPY[prefillStatus] ?? null

  // 테마를 고르고 들어왔으면 '1. 목적'에 테마 이름을 채워요. (D-1a와 같은 임시 데이터 사용)
  // 테마 데이터에 region이 적혀 있을 때만 그 권역을 조건(region)에 넣어요. → SES-01 region으로 전송
  //   D-1 '이 카드로 시작하기'와 D-1a '이 테마로 시작하기'는 둘 다 themeId만 넘기므로 여기서 같은 방식으로 처리돼요.
  //   region이 null인 테마에 권역을 임의로 채우지 않아요. 목적지를 직접 고른 경우(parkId)는 그 값을 그대로 둬요.
  //   D-4에서 돌아온 경우(restoredConditions)는 사용자가 고친 목적·권역을 덮어쓰지 않도록 건너뛰어요.
  useEffect(() => {
    if (!themeId || restoredConditions) return

    let ignore = false

    getThemeDetail(themeId)
      .then((theme) => {
        if (ignore) return
        const park = PARK_LABELS[theme.region]
        setField('purpose', park ? `${theme.themeName} · ${park}` : theme.themeName)
        if (theme.region && !parkId) setField('region', theme.region)
        // 실제 모드 DB 테마 사진 주소 (D-4 상단 배경용. 없으면 null → 초록 배경)
        if (theme.imageUrl) setField('themeImageUrl', theme.imageUrl)
      })
      .catch(() => {
        // 테마를 못 찾으면 기본값을 그대로 둬요.
      })

    return () => {
      ignore = true
    }
  }, [themeId, parkId, restoredConditions, setField])

  // 가용시간 검증 (당일: 귀가 > 출발 / 1박 2일: 귀가는 다음 날)
  const availableTimeError = getAvailableTimeError(conditions)

  const [isSubmitting, setIsSubmitting] = useState(false)
  const [submitError, setSubmitError] = useState('')

  // 1) 게스트 토큰 확인(실제 모드만) 2) SES-01 저장 3) sessionId와 함께 D-4로
  const handleNext = async () => {
    if (availableTimeError || isSubmitting) return

    // 날짜·출발지·가용시간은 이제 미리 채우지 않아서, 비어 있으면 서버로 보내기 전에 알려줘요
    const missingFields = getMissingTripFields(conditions)
    if (missingFields.length > 0) {
      setSubmitError(`${missingFields.join(', ')}을(를) 입력해 주세요.`)
      return
    }

    setIsSubmitting(true)
    setSubmitError('')
    try {
      const session = await createSession(toSessionRequest(conditions))
      // D-4로 가기 전에 지금 D-3 기록에 입력값을 남겨 둬요. (D-1/D-1a에서 받은 themeId·parkId는 그대로)
      // → D-4에서 뒤로가기(navigate(-1))를 하면 이 기록으로 돌아와 입력값이 복원돼요. 브라우저 뒤로가기도 같아요.
      navigate('/discover', { replace: true, state: { ...location.state, conditions, prefillStatus, refineInput } })
      navigate('/discover/refine', { state: { conditions, sessionId: session.sessionId, refineInput } })
    } catch (error) {
      // 서버 업무 오류는 그 문구, 연결 실패는 연결 문구, 그 밖은 공통 문구
      setSubmitError(getErrorMessage(error, '여행 조건을 저장하지 못했어요. 잠시 후 다시 시도해 주세요.'))
      setIsSubmitting(false)
    }
  }

  return (
    <div className="d3-page">
      <Header title="여행 조건 입력" onBack={() => navigate(-1)} />

      <main className="d3-content">
        {/* 기본 취향 불러오기 안내 (mock: 늘 '불러왔어요', 실제: USR-04 결과에 따라) */}
        {prefillCopy && (
          <div role={prefillStatus === PREFILL_STATUS.ERROR ? 'alert' : 'status'}>
            <Card title={prefillCopy.title} description={prefillCopy.description} />
          </div>
        )}

        <div className="d3-fields">
          <PurposeField
            label="1. 목적"
            value={conditions.purpose}
            onChange={(value) => setField('purpose', value)}
          />

          <DateField
            label="2. 날짜"
            date={conditions.date}
            durationType={conditions.durationType}
            onDateChange={(value) => setField('date', value)}
            onDurationChange={(value) => setField('durationType', value)}
          />

          <CompanionField
            label="3. 동반자"
            value={conditions.companion}
            onChange={(value) => setField('companion', value)}
          />

          <DepartureField
            label="4. 출발지"
            value={conditions.departurePoint}
            onChange={(value) => setField('departurePoint', value)}
          />

          <AvailableTimeField
            label="5. 가용시간"
            start={conditions.availableTimeStart}
            end={conditions.availableTimeEnd}
            onStartChange={(value) => setField('availableTimeStart', value)}
            onEndChange={(value) => setField('availableTimeEnd', value)}
            error={availableTimeError}
          />

          <WalkLevelField
            label="6. 보행량"
            value={conditions.walkLevel}
            onChange={(value) => setField('walkLevel', value)}
          />

          <TransportField
            label="7. 이동수단"
            value={conditions.transport}
            onChange={(value) => setField('transport', value)}
          />
        </div>

        <LodgingSection
          label="8. 숙박"
          durationType={conditions.durationType}
          onDurationChange={(value) => setField('durationType', value)}
          accommodationNeeded={conditions.accommodationNeeded}
          accommodationType={conditions.accommodationType}
          onNeededChange={setAccommodationNeeded}
          onTypeChange={(value) => setField('accommodationType', value)}
        />

        {submitError && (
          <p className="d3-submit-error" role="alert">
            {submitError}
          </p>
        )}
        <Button onClick={handleNext} disabled={isSubmitting}>
          {isSubmitting ? '조건을 저장하는 중이에요' : '다음 단계'}
        </Button>
      </main>
    </div>
  )
}

export default DiscoverPage
