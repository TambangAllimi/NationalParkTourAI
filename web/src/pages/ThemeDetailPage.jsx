import { useEffect, useState } from 'react'
import { useNavigate, useParams } from 'react-router'

import Header from '../components/common/Header.jsx'
import Badge from '../components/common/Badge.jsx'
import Button from '../components/common/Button.jsx'
import TabBar from '../components/common/TabBar.jsx'
import { getErrorMessage } from '../api/apiClient.js'
import { THEME_NOT_READY_MESSAGE, canStartWithTheme, getThemeDetail } from '../api/themeApi.js'
import { CATEGORY_META } from './journey/journeyOptions.js'

import './ThemeDetailPage.css'

/*
  D-1a 테마 상세·스토리 (Figma node 3:588)

  주소: /themes/:themeId  (D-1 테마 카드를 누르면 들어와요)
  데이터: api/themeApi.js의 getThemeDetail()  ← THM-02 GET /api/v1/themes/{themeId}
  화면은 영역별 작은 컴포넌트(ThemeHero, MiniItinerary ...)로 나눠서 디자인이 바뀌면 그 부분만 고치면 돼요.
*/

// 반달이 아바타 이미지 자리 (D-1과 같은 공통 아이콘). 파일이 없으면 이미지만 숨겨요.
const BANDALI_IMAGE = '/images/characters/bandali/icon.png'

function hideOnError(event) {
  event.currentTarget.style.display = 'none'
}

function ThemeDetailPage() {
  const { themeId } = useParams()
  const navigate = useNavigate()

  // 어떤 themeId의 결과인지 함께 저장해서, 주소가 바뀌면 자동으로 '불러오는 중'이 돼요.
  const [result, setResult] = useState({ themeId: null, theme: null, error: null })

  useEffect(() => {
    let ignore = false

    getThemeDetail(themeId)
      .then((theme) => {
        if (!ignore) setResult({ themeId, theme, error: null })
      })
      .catch((error) => {
        if (!ignore) setResult({ themeId, theme: null, error })
      })

    // 화면을 떠나거나 themeId가 바뀌면 이전 응답은 무시해요.
    return () => {
      ignore = true
    }
  }, [themeId])

  const isLoading = result.themeId !== themeId
  const { theme, error } = result

  const goHome = () => navigate('/home')

  // 목적지 연결이 안 된 테마로 시작하려 했는지 (안내 문구 표시용)
  const [notReadyThemeId, setNotReadyThemeId] = useState(null)

  // D-3 조건 입력으로 이동. D-1의 '이 카드로 시작하기'와 같은 정책(api/themeApi.js)으로
  // 테마에 목적지 권역(region)이 있을 때만 themeId를 넘겨요.
  const handleStart = () => {
    if (!canStartWithTheme(theme)) {
      setNotReadyThemeId(themeId)
      return
    }
    navigate('/discover', { state: { themeId } })
  }

  return (
    <div className="d1a-page">
      <Header title="테마 상세" onBack={goHome} />

      <main className="d1a-content">
        {isLoading && <p className="d1a-status">테마를 불러오는 중이에요.</p>}

        {!isLoading && error && (
          <>
            <p className="d1a-status">{getErrorMessage(error, '테마 정보를 찾을 수 없어요.')}</p>
            <Button variant="secondary" onClick={goHome}>
              다른 테마 보기
            </Button>
          </>
        )}

        {!isLoading && theme && (
          <>
            <ThemeHero imageUrl={theme.imageUrl} />
            <BandaliGreeting />
            <ThemeStory theme={theme} />
            <ThemeTags tags={theme.tags} />
            <MiniItinerary items={theme.items} />
            <ThemeSummary
              duration={theme.estimatedDurationLabel}
              difficulty={theme.difficultyLabel}
            />

            <div className="d1a-actions">
              <Button onClick={handleStart}>이 테마로 시작하기</Button>
              {notReadyThemeId === themeId && (
                <p className="d1a-start-notice" role="status">
                  {THEME_NOT_READY_MESSAGE}
                </p>
              )}
              <Button variant="secondary" onClick={goHome}>
                다른 테마 보기
              </Button>
            </div>
          </>
        )}
      </main>

      <div className="d1a-tabbar">
        <TabBar activeTab="home" />
      </div>
    </div>
  )
}

/* =========================
   화면 영역별 컴포넌트
========================= */

// 대표 사진. 사진 파일이 없으면 초록 배경만 보여요.
function ThemeHero({ imageUrl }) {
  return (
    <div className="d1a-hero">
      {imageUrl && (
        <img className="d1a-hero-image" src={imageUrl} alt="" onError={hideOnError} />
      )}
      <div className="d1a-hero-overlay" />
    </div>
  )
}

function BandaliGreeting() {
  return (
    <section className="d1a-bandali">
      <div className="d1a-bandali-avatar">
        <img src={BANDALI_IMAGE} alt="반달이" onError={hideOnError} />
      </div>

      <div className="d1a-bandali-bubble">
        <span className="d1a-bandali-name">반달이</span>
        <p className="d1a-bandali-message">이 테마의 분위기와 코스를 함께 살펴봐요! 🌿</p>
      </div>
    </section>
  )
}

function ThemeStory({ theme }) {
  return (
    <section className="d1a-story">
      <span className="d1a-story-label">JOURNEY THEME</span>
      <h1 className="d1a-story-title">
        {theme.themeName}
        {theme.titleEmoji && ` ${theme.titleEmoji}`}
      </h1>
      {theme.introStory && <p className="d1a-story-description">{theme.introStory}</p>}
    </section>
  )
}

function ThemeTags({ tags = [] }) {
  if (tags.length === 0) return null

  return (
    <div className="d1a-tags">
      {tags.map((tag) => (
        <Badge key={tag} className="d1a-tag">
          {tag}
        </Badge>
      ))}
    </div>
  )
}

// '체류 약 40분 · 탐방·자연'. 체류시간이 없으면 그 부분만 빼요.
function getItemMeta({ stayMinutes, category }) {
  const categoryLabel = CATEGORY_META[category]?.label ?? category
  return [stayMinutes ? `체류 약 ${stayMinutes}분` : null, categoryLabel].filter(Boolean).join(' · ')
}

function MiniItinerary({ items = [] }) {
  if (items.length === 0) return null

  return (
    <section className="d1a-itinerary">
      <h2 className="d1a-itinerary-title">미니 일정 미리보기</h2>

      <ol className="d1a-itinerary-list">
        {items.map((item, index) => (
          <li key={item.seqNo} className="d1a-itinerary-step">
            <span className="d1a-itinerary-number">
              {String(index + 1).padStart(2, '0')}
            </span>

            <div className="d1a-itinerary-text">
              <span className="d1a-itinerary-name">{item.name}</span>
              <span className="d1a-itinerary-meta">
                {getItemMeta(item)}
              </span>
            </div>
          </li>
        ))}
      </ol>
    </section>
  )
}

function ThemeSummary({ duration, difficulty }) {
  if (!duration && !difficulty) return null

  return (
    <div className="d1a-summary">
      <SummaryItem label="예상 소요시간" value={duration} />
      <SummaryItem label="난이도" value={difficulty} />
    </div>
  )
}

function SummaryItem({ label, value }) {
  return (
    <div className="d1a-summary-item">
      <span className="d1a-summary-label">{label}</span>
      <span className="d1a-summary-value">{value ?? '-'}</span>
    </div>
  )
}

export default ThemeDetailPage
