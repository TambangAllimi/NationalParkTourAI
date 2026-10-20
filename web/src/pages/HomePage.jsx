import { useRef, useState } from 'react'
import { useNavigate } from 'react-router'

import Header from '../components/common/Header.jsx'
import Badge from '../components/common/Badge.jsx'
import Button from '../components/common/Button.jsx'
import TabBar from '../components/common/TabBar.jsx'
import { THEME_NOT_READY_MESSAGE, canStartWithTheme, getThemeDetail } from '../api/themeApi.js'

import './HomePage.css'

/*
  D-1 테마 카드 추천 (Figma node 3:538)

  지금은 디자인·레이아웃 단계라 백엔드 API를 부르지 않고 아래 임시 데이터로 화면을 그려요.
  첫 번째 카드만 Figma 문구 그대로이고, 나머지 4장은 점(●) 5개에 맞춰 넣은 자리표시 데이터예요.
  나중에 추천 API가 정해지면 이 배열을 API 응답으로 바꾸면 돼요.
*/

// Claude가 적은 임시 문구입니다. 추후 확정 시 수정 예정
const THEME_CARDS = [
  {
    id: 'healing',
    title: '느긋한 힐링',
    description: '서두르지 않고, 가을 숲의 결을 따라 머무는 여행',
    places: ['조각공원 길', '단풍 탐방로', '휴식 공간'],
  },
  {
    id: 'trekking',
    title: '가벼운 트레킹',
    description: '(임시 문구) 무리 없는 코스로 숲길을 걷는 여행',
    places: ['탐방로 입구', '전망대'],
  },
  {
    id: 'photo',
    title: '사진 명소 산책',
    description: '(임시 문구) 계절 풍경을 사진으로 남기는 여행',
    places: ['포토 스팟', '계곡'],
  },
  {
    id: 'family',
    title: '가족과 함께',
    description: '(임시 문구) 아이와 어르신도 편하게 즐기는 여행',
    places: ['평탄한 길', '쉼터'],
  },
  {
    id: 'culture',
    title: '역사·문화 탐방',
    description: '(임시 문구) 사찰과 문화유산을 둘러보는 여행',
    places: ['사찰', '문화유산'],
  },
]

// 파일럿 국립공원 2곳 (Figma "이미 가고 싶은 곳이 정해져 있나요?" 영역)
const DESTINATIONS = [
  { id: 'naejangsan', label: '내장산국립공원 · 정읍' },
  { id: 'deogyusan', label: '덕유산국립공원 · 무주' },
]

/*
  Figma 이미지 파일 자리. web/public/images/d1/ 폴더에 같은 이름으로 넣으면 화면에 나타나요.
  파일이 아직 없으면 이미지는 숨기고 색 배경만 보여줘요.
*/
const IMAGES = {
  landscape: '/images/d1/landscape.jpg',
  bandali: '/images/d1/bandali.png',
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

  const lastIndex = THEME_CARDS.length - 1
  const currentCard = THEME_CARDS[currentIndex]

  const goPrev = () => {
    setCurrentIndex((index) => Math.max(index - 1, 0))
  }

  const goNext = () => {
    setCurrentIndex((index) => Math.min(index + 1, lastIndex))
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
  const handleStart = async () => {
    const themeId = currentCard.id
    const theme = await getThemeDetail(themeId).catch(() => null)

    if (!canStartWithTheme(theme)) {
      setNotReadyThemeId(themeId)
      return
    }

    navigate('/discover', { state: { themeId } })
  }

  // 카드를 누르면 D-1a 테마 상세로 이동해요.
  const handleCardClick = () => {
    navigate(`/themes/${currentCard.id}`)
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
            AI가 지난 여행의 선호와 오늘의 상황을 바탕으로 테마를 추천해요.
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
          <div
            className="d1-carousel-track"
            onTouchStart={handleTouchStart}
            onTouchEnd={handleTouchEnd}
          >
          

            <article
              className="d1-card"
              role="button"
              tabIndex={0}
              aria-label={`${currentCard.title} 테마 상세 보기`}
              onClick={handleCardClick}
              onKeyDown={handleCardKeyDown}
            >
              <img
                className="d1-card-image"
                src={IMAGES.landscape}
                alt=""
                onError={hideOnError}
              />
              <div className="d1-card-scrim" />

              <Badge className="d1-card-label">
                오늘의 추천
              </Badge>

              <div className="d1-card-details">
                <div className="d1-card-copy">
                  <h2 className="d1-card-title">{currentCard.title}</h2>
                  <p className="d1-card-description">{currentCard.description}</p>
                </div>

                <div className="d1-card-tags">
                  {currentCard.places.map((place) => (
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
              disabled={currentIndex === 0}
              aria-label="이전 테마"
            >
              {'<'}
            </button>

            <div className="d1-pagination-dots">
              {THEME_CARDS.map((card, index) => (
                <button
                  key={card.id}
                  type="button"
                  className={`d1-pagination-dot ${index === currentIndex ? 'active' : ''}`}
                  onClick={() => setCurrentIndex(index)}
                  aria-label={`${index + 1}번째 테마`}
                  aria-current={index === currentIndex}
                />
              ))}
            </div>

            <button
              type="button"
              className="d1-pagination-button"
              onClick={goNext}
              disabled={currentIndex === lastIndex}
              aria-label="다음 테마"
            >
              {'>'}
            </button>
          </div>
        </section>

        <div className="d1-action">
          <Button onClick={handleStart}>이 카드로 시작하기</Button>
          {notReadyThemeId === currentCard.id && (
            <p className="d1-start-notice" role="status">
              {THEME_NOT_READY_MESSAGE}
            </p>
          )}
        </div>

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
