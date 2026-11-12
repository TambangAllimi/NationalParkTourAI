import { useEffect, useRef, useState } from 'react'

import { getMyProfile, getProfileHistory, keepProfileDraft, saveMyProfile } from '../../api/userProfileApi.js'
import BandaliProfileCard from './BandaliProfileCard.jsx'
import PastJourneySummary from './PastJourneySummary.jsx'
import PreferenceSection from './PreferenceSection.jsx'
import SuggestedPreferences from './SuggestedPreferences.jsx'
import {
  PROFILE_VIEW,
  applySuggestion,
  getProfileBandali,
  isProfileEmpty,
  isSameProfile,
  toggleProfileValue,
  visibleSuggestions,
} from './profileHelpers.js'
import { PREFERENCE_SECTIONS, PROFILE_COPY } from './profileOptions.js'

/*
  R-4 취향 탭 (Figma 4015:822)
  위→아래: 안내 → 나만의 반달이 → 취향 섹션 5개 → 추천 → 과거 여정 → [내 취향 정보 저장]

  값 세 가지를 따로 들고 있어요
  - savedProfile: 마지막으로 저장한 값
  - draftProfile: 화면에서 고치는 중인 값 (저장 전엔 어디에도 반영 안 돼요)
  - suggestions: 지난 여행으로 계산한 추천 (눌러야 draft에 들어가요, 자동 저장 없음)
  저장은 R-4에 그대로 머물러요(D-3로 이동하지 않아요). 실패해도 draft는 그대로예요.
  저장 성공 뒤에는 서버 응답(실제 모드 USR-03)으로 saved·draft를 함께 맞춰요.
*/
function PreferencesPanel({ hidden, loadScenario, saveScenario, onNotice, onOpenJourney }) {
  const [profileState, setProfileState] = useState({ status: PROFILE_VIEW.LOADING })
  const [history, setHistory] = useState({ status: PROFILE_VIEW.LOADING, journeys: [], suggestions: [] })
  const [saveStatus, setSaveStatus] = useState('idle') // idle | saving | error
  const [reloadCount, setReloadCount] = useState(0)
  // 같은 순간 두 번 눌러도 저장 요청은 한 번만
  const savingRef = useRef(false)

  useEffect(() => {
    let ignore = false
    getMyProfile({ scenario: loadScenario })
      .then((data) => {
        if (!ignore) setProfileState({ status: PROFILE_VIEW.READY, ...data })
      })
      .catch(() => {
        if (!ignore) setProfileState({ status: PROFILE_VIEW.ERROR })
      })
    return () => {
      ignore = true
    }
  }, [loadScenario, reloadCount])

  useEffect(() => {
    let ignore = false
    getProfileHistory()
      .then((data) => {
        if (!ignore) setHistory({ status: PROFILE_VIEW.READY, ...data })
      })
      .catch(() => {
        if (!ignore) setHistory({ status: PROFILE_VIEW.ERROR, journeys: [], suggestions: [] })
      })
    return () => {
      ignore = true
    }
  }, [])

  const handleRetry = () => {
    setProfileState({ status: PROFILE_VIEW.LOADING })
    setReloadCount((count) => count + 1)
  }

  const updateDraft = (draftProfile, draftRepresentativeStyle) => {
    setProfileState((prev) => ({ ...prev, draftProfile, draftRepresentativeStyle }))
    keepProfileDraft(draftProfile, draftRepresentativeStyle)
  }

  if (profileState.status !== PROFILE_VIEW.READY) {
    return (
      <div className="r4-panel" id="r4-panel-prefs" role="tabpanel" aria-labelledby="r4-tab-prefs" hidden={hidden}>
        {profileState.status === PROFILE_VIEW.LOADING && <p className="b1-status">내 취향 정보를 불러오는 중이에요.</p>}
        {profileState.status === PROFILE_VIEW.ERROR && (
          <div className="r3-error" role="alert">
            <p>{PROFILE_COPY.loadFailed}</p>
            <button type="button" className="r3-retry" onClick={handleRetry}>
              다시 시도
            </button>
          </div>
        )}
      </div>
    )
  }

  const { savedProfile, draftProfile, representativeStyle, draftRepresentativeStyle } = profileState
  const isDirty = !isSameProfile(savedProfile, draftProfile) || representativeStyle !== draftRepresentativeStyle
  const bandali = getProfileBandali(draftProfile, draftRepresentativeStyle)
  const suggestions = visibleSuggestions(history.suggestions, draftProfile)
  const isSaving = saveStatus === 'saving'

  const handleToggle = (field, value) => updateDraft(toggleProfileValue(draftProfile, field, value), draftRepresentativeStyle)
  const handleApply = (suggestion) => updateDraft(applySuggestion(draftProfile, suggestion), draftRepresentativeStyle)
  const handleStyleChange = (style) => updateDraft(draftProfile, style)

  const handleSave = () => {
    if (savingRef.current) return
    savingRef.current = true
    setSaveStatus('saving')
    saveMyProfile(draftProfile, { representativeStyle: draftRepresentativeStyle, scenario: saveScenario })
      .then((result) => {
        setProfileState((prev) => ({
          ...prev,
          savedProfile: result.savedProfile,
          draftProfile: result.savedProfile,
          representativeStyle: result.representativeStyle,
          draftRepresentativeStyle: result.representativeStyle,
          savedAt: result.savedAt,
        }))
        setSaveStatus('idle')
        onNotice(PROFILE_COPY.saved)
      })
      .catch(() => setSaveStatus('error')) // 고른 값(draft)은 그대로 → 다시 저장 가능
      .finally(() => {
        savingRef.current = false
      })
  }

  return (
    <div className="r4-panel" id="r4-panel-prefs" role="tabpanel" aria-labelledby="r4-tab-prefs" hidden={hidden}>
      <div className="r4-info">
        <strong>
          <span aria-hidden="true">💡</span> {PROFILE_COPY.infoTitle}
        </strong>
        <span>
          {isProfileEmpty(savedProfile) ? '아직 저장한 취향이 없어요. 아래에서 골라 저장해 보세요.' : PROFILE_COPY.infoText}
        </span>
      </div>

      <BandaliProfileCard
        bandali={bandali}
        isPreview={isDirty}
        representativeStyle={draftRepresentativeStyle}
        onStyleChange={handleStyleChange}
      />

      {PREFERENCE_SECTIONS.map((section) => (
        <PreferenceSection key={section.field} section={section} profile={draftProfile} onToggle={handleToggle} />
      ))}

      <SuggestedPreferences suggestions={suggestions} onApply={handleApply} />

      <PastJourneySummary status={history.status} journeys={history.journeys} onOpenJourney={onOpenJourney} />

      <div className="r4-save">
        {saveStatus === 'error' && (
          <p className="r4-save-error" role="alert">
            {PROFILE_COPY.saveFailed}
          </p>
        )}
        <button type="button" className="r4-save-button" onClick={handleSave} disabled={!isDirty || isSaving}>
          {isSaving ? PROFILE_COPY.saving : PROFILE_COPY.saveButton}
        </button>
        {!isDirty && !isSaving && <p className="r4-save-hint">바꾼 내용이 없어요.</p>}
      </div>
    </div>
  )
}

export default PreferencesPanel
