import { useState } from 'react'

import { BANDALI_STYLE_CHOICES, PROFILE_COPY } from './profileOptions.js'

/*
  나만의 반달이 (R-4에서만 써요. D-4·B-1·M-3·M-1 날씨·지도 캐릭터와는 상관없어요)
  - 미리 만든 이미지 중 하나를 고르기만 해요(profileHelpers.getProfileBandali). 합성·서버 저장 없음.
  - 이미지 파일이 없으면 자리 표시를 보여줘요.
  - 대표 스타일 고르기는 프론트 보관함에만 남아요(서버 필드 없음).
*/
function BandaliProfileCard({ bandali, isPreview, representativeStyle, onStyleChange }) {
  const [failedImages, setFailedImages] = useState(() => new Set())
  const showImage = bandali.image && !failedImages.has(bandali.image)

  return (
    <section className="r4-bandali" aria-labelledby="r4-bandali-title">
      <h2 className="r4-section-title" id="r4-bandali-title">
        <span aria-hidden="true">🐻</span> 나만의 반달이
      </h2>
      <p className="r4-section-sub">{bandali.caption}</p>

      {isPreview && (
        <p className="r4-preview-note" role="status">
          ✦ {PROFILE_COPY.previewNote}
        </p>
      )}

      <div className="r4-bandali-frame">
        {showImage ? (
          <img
            src={bandali.image}
            alt={`${bandali.label} 스타일 반달이`}
            onError={() => setFailedImages((prev) => new Set(prev).add(bandali.image))}
          />
        ) : (
          <span className="r4-bandali-placeholder" role="img" aria-label={`${bandali.label} 스타일 반달이 (이미지 준비 중)`}>
            <strong>반달이</strong>
            <span>{bandali.label} 스타일</span>
          </span>
        )}
      </div>

      <div className="r4-style-row" role="group" aria-label="반달이 대표 스타일">
        <span className="r4-style-label">대표 스타일</span>
        {BANDALI_STYLE_CHOICES.map((choice) => {
          const active = choice.value === representativeStyle
          return (
            <button
              key={choice.label}
              type="button"
              className={`r4-style-chip${active ? ' is-active' : ''}`}
              aria-pressed={active}
              onClick={() => onStyleChange(choice.value)}
            >
              {choice.label}
            </button>
          )
        })}
      </div>
    </section>
  )
}

export default BandaliProfileCard
