import { useEffect, useRef, useState } from 'react'
import { useNavigate } from 'react-router'

import Header from '../components/common/Header.jsx'
import Badge from '../components/common/Badge.jsx'
import Button from '../components/common/Button.jsx'
import TabBar from '../components/common/TabBar.jsx'
import { getErrorMessage } from '../api/apiClient.js'
import { THEME_NOT_READY_MESSAGE, canStartWithTheme, getThemeList } from '../api/themeApi.js'

import './HomePage.css'

/*
  D-1 테마 카드 추천 (Figma node 3:538)

  THM-01 GET /api/v1/themes 의 DB 테마로 카드를 그려요(themeApi.getThemeList). mock 모드도 같은 모양의 임시 데이터예요.
  - 카드 id는 DB 숫자 themeId → /themes/{id}, D-3 state.themeId
  - 제목 themeName · 한 줄 설명 summary · 칩 tags · 사진 imageUrl(없으면 초록 배경만)
  - '오늘의 추천'은 아직 개인화 없이 서버 sort_order 순서 그대로예요.
  - 불러오는 중 / 실패(다시 시도) / 테마 없음을 따로 보여주고, 임시 카드로 바꾸지 않아요.
*/

// 파일럿 국립공원 2곳 (Figma "이미 가고 싶은 곳이 정해져 있나요?" 영역)
const DESTINATIONS = [
  { id: 'naejangsan', label: '내장산국립공원 · 정읍' },
  { id: 'deogyusan', label: '덕유산국립공원 · 무주' },
]

/*
  Figma 이미지 파일 자리. web/public/images/d1/ 폴더에 같은 이름으로 넣으면 화면에 나타나요.
  파일이 아직 없으면 이미지는 숨기고 색 배경만 보여줘요.
  테마 카드 사진 경로는 서버(theme_card.image_url)가 줘요. (null인 카드는 초록 배경만)
  반달이 같은 캐릭터 이미지는 여러 화면이 같이 쓰니까 public/images/characters/bandali/ 에 둬요.
*/
const IMAGES = {
  bandali: '/images/characters/bandali/icon.png', // 공통 반달이 아이콘 (D-1a · B-1과 같은 파일)
  mapPin: '/images/d1/map-pin.svg',
}

// 이미지 파일이 없을 때(404) 깨진 아이콘 대신 그냥 숨겨요.
function hideOnError(event) {
  event.currentTarget.style.display = 'none'
}

const SWIPE_THRESHOLD = 40

function HomePage() {
  const navigate = useNavigate()
  const [currentIndex, setCurrentIndex] = useState(0)
  // 목적지 연결이 안 된 테마 카드 id (그 카드를 보고 있을 때만 안내 문구를 보여줘요)
  const [notReadyThemeId, setNotReadyThemeId] = useState(null)
  const touchStartX = useRef(null)

  // 테마 목록 { key, cards, error }. key가 지금 요청과 다르면 불러오는 중이에요.
  const [reloadCount, setReloadCount] = useState(0)
  const [themeResult, setThemeResult] = useState({ key: null, cards: [], error: null })

  useEffect(() => {
    const controller = new AbortController()
    getThemeList({ signal: controller.signal })
      .then((cards) => {
        if (!controller.signal.aborted) setThemeResult({ key: reloadCount, cards, error: null })
      })
      .catch((error) => {
        if (!controller.signal.aborted) setThemeResult({ key: reloadCount, cards: [], error })
      })
    return () => controller.abort()
  }, [reloadCount])

  const listStatus = themeResult.key !== reloadCount ? 'loading' : themeResult.error ? 'error' : 'ready'
  const cards = listStatus === 'ready' ? themeResult.cards : []
  const retryThemes = () => setReloadCount((count) => count + 1)

  const lastIndex = Math.max(cards.length - 1, 0)
  const safeIndex = Math.min(currentIndex, lastIndex)
  const currentCard = cards[safeIndex] ?? null

  const goPrev = () => {
    setCurrentIndex(Math.max(safeIndex - 1, 0))
  }

  const goNext = () => {
    setCurrentIndex(Math.min(safeIndex + 1, lastIndex))
  }

  // 모바일에서 카드를 좌우로 밀어 넘길 수 있게 해요.
  const handleTouchStart = (event) => {
    touchStartX.current = event.touches[0].clientX
  }

  const handleTouchEnd = (event) => {
    if (touchStartX.current === null) return

    const distance = event.changedTouches[0].clientX - touchStartX.current
    touchStartX.current = null

    if (distance > SWIPE_THRESHOLD) goPrev()
    if (distance < -SWIPE_THRESHOLD) goNext()
  }

  // 테마에 목적지 권역(region)이 있을 때만 D-3 조건 입력으로 이동해요. (D-1a와 같은 정책, api/themeApi.js)
  const handleStart = () => {
    if (!currentCard) return
    const themeId = currentCard.themeId

    // 목록 응답에 region이 이미 있어서 상세를 다시 부르지 않아요.
    if (!canStartWithTheme(currentCard)) {
      setNotReadyThemeId(themeId)
      return
    }

    navigate('/discover', { state: { themeId } })
  }

  // 카드를 누르면 D-1a 테마 상세로 이동해요.
  const handleCardClick = () => {
    if (!currentCard) return
    navigate(`/themes/${currentCard.themeId}`)
  }

  const handleCardKeyDown = (event) => {
    if (event.key === 'Enter' || event.key === ' ') {
      event.preventDefault()
      handleCardClick()
    }
  }

  const handleDestination = (destinationId) => {
    navigate('/discover', { state: { parkId: destinationId } })
  }

  return (
    <div className="d1-page">
      <Header variant="brand" title="국립공원 Journey" subtitle="홈" />

      <main className="d1-content">
        <section className="d1-intro">
          <h1 className="d1-intro-title">오늘은 어떤 여행을 원하세요?</h1>
          <p className="d1-intro-description">
            마음에 드는 테마를 골라보세요. 여행 조건에 맞춰 AI가 일정을 만들어 드려요.
          </p>
        </section>

        <section className="d1-bandali">
          <div className="d1-bandali-avatar">
            <img src={IMAGES.bandali} alt="반달이" onError={hideOnError} />
          </div>

          <div className="d1-bandali-bubble">
            <span className="d1-bandali-name">반달이</span>
            <p className="d1-bandali-message">
              오늘 기분에 딱 맞는 테마를 골라봐요! 👋
            </p>
          </div>
        </section>

        <section className="d1-carousel" aria-label="추천 테마 카드">
          {!currentCard && (
            <div className="d1-theme-status" role="status">
              {listStatus === 'loading' && <p>테마를 불러오는 중이에요.</p>}
              {listStatus === 'error' && (
                <>
                  <p>{getErrorMessage(themeResult.error, '테마를 불러오지 못했어요.')}</p>
                  <Button variant="secondary" onClick={retryThemes}>
                    다시 시도
                  </Button>
                </>
              )}
              {listStatus === 'ready' && (
                <p>아직 준비된 테마가 없어요. 아래에서 가고 싶은 국립공원을 바로 골라 주세요.</p>
              )}
            </div>
          )}

          {currentCard && (
            <>
              <div
                className="d1-carousel-track"
                onTouchStart={handleTouchStart}
                onTouchEnd={handleTouchEnd}
              >
          

                <article
                  className="d1-card"
                  role="button"
                  tabIndex={0}
                  aria-label={`${currentCard.themeName} 테마 상세 보기`}
                  onClick={handleCardClick}
                  onKeyDown={handleCardKeyDown}
                >
                  {/* key: 카드가 바뀌면 이미지를 새로 그려서, 앞 카드의 실패(숨김) 상태가 남지 않게 해요 */}
                  {currentCard.imageUrl && (
                    <img
                      key={currentCard.imageUrl}
                      className="d1-card-image"
                      src={currentCard.imageUrl}
                      alt=""
                      onError={hideOnError}
                    />
                  )}
                  <div className="d1-card-scrim" />

                  <Badge className="d1-card-label">
                    오늘의 추천
                  </Badge>

                  <div className="d1-card-details">
                    <div className="d1-card-copy">
                      <h2 className="d1-card-title">{currentCard.themeName}</h2>
                      <p className="d1-card-description">{currentCard.summary}</p>
                    </div>

                    <div className="d1-card-tags">
                      {currentCard.tags.map((place) => (
                        <Badge key={place} className="d1-card-tag">
                          {place}
                        </Badge>
                      ))}
                    </div>
                  </div>
                </article>

            
              </div>

              <div className="d1-pagination">
                <button
                  type="button"
                  className="d1-pagination-button"
                  onClick={goPrev}
                  disabled={safeIndex === 0}
                  aria-label="이전 테마"
                >
                  {'<'}
                </button>

                <div className="d1-pagination-dots">
                  {cards.map((card, index) => (
                    <button
                      key={card.themeId}
                      type="button"
                      className={`d1-pagination-dot ${index === safeIndex ? 'active' : ''}`}
                      onClick={() => setCurrentIndex(index)}
                      aria-label={`${index + 1}번째 테마`}
                      aria-current={index === safeIndex}
                    />
                  ))}
                </div>

                <button
                  type="button"
                  className="d1-pagination-button"
                  onClick={goNext}
                  disabled={safeIndex === lastIndex}
                  aria-label="다음 테마"
                >
                  {'>'}
                </button>
              </div>
            </>
          )}
        </section>

        {currentCard && (
          <div className="d1-action">
            <Button onClick={handleStart}>이 카드로 시작하기</Button>
            {notReadyThemeId === currentCard.themeId && (
              <p className="d1-start-notice" role="status">
                {THEME_NOT_READY_MESSAGE}
              </p>
            )}
          </div>
        )}

        <section className="d1-destinations">
          <p className="d1-destinations-title">이미 가고 싶은 곳이 정해져 있나요?</p>

          <div className="d1-destinations-list">
            {DESTINATIONS.map((destination) => (
              <button
                key={destination.id}
                type="button"
                className="d1-destination"
                onClick={() => handleDestination(destination.id)}
              >
                <img
                  className="d1-destination-icon"
                  src={IMAGES.mapPin}
                  alt=""
                  width="14"
                  height="14"
                  onError={hideOnError}
                />
                {destination.label}
              </button>
            ))}
          </div>
        </section>
      </main>

      <div className="d1-tabbar">
        <TabBar activeTab="home" />
      </div>
    </div>
  )
}

export default HomePage
