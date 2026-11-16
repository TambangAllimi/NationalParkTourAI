import { useState } from 'react'

import { BANDALI_IMAGE, KKOMI_ICON_IMAGE, RECORD_INTRO } from './recordCharacters.js'

/*
  R-1 상단 반달이·꼬미 안내 (Figma R-1 34:610 말풍선 두 줄)

  props
  - mode: 'IN_PROGRESS' | 'COMPLETED'
  - introSeen: 여행 종료 인사를 이미 확인했는지 (journeyId 기록에 저장돼요)
  - onConfirm(): 첫 인사 '확인' → 접힌 작은 안내로 바뀌어요

  - COMPLETED + 처음: 반달이 인사 + 꼬미 안내(역할 전환) + [확인]
  - COMPLETED + 확인 후: 접힌 한 줄 안내 (누르면 다시 펼쳐 볼 수 있어요)
  - IN_PROGRESS: 꼬미 한 줄 안내만 ('여행 종료 수고했어요' 인사 없음)
*/
function CharacterAvatar({ image, name }) {
  const [failed, setFailed] = useState(false)
  return (
    <span className="r1-avatar" aria-hidden="true">
      {image && !failed ? (
        <img src={image} alt="" onError={() => setFailed(true)} />
      ) : (
        <span className="r1-avatar-placeholder">{name}</span>
      )}
    </span>
  )
}

// 대사 글꼴은 화자로 정해요: 반달이 → 반달이체, 꼬미 → 꼬미체 (styles/character-fonts.css)
const SPEECH_FONT_CLASS = { BANDALI: 'bandali-speech', KKOMI: 'kkomi-speech' }

function SpeechRow({ speaker, image, name, text }) {
  return (
    <div className="r1-speech-row">
      <CharacterAvatar image={image} name={name} />
      <p className="r1-speech">
        <strong className="r1-speech-name">{name}</strong>
        <span className={SPEECH_FONT_CLASS[speaker]}>{text}</span>
      </p>
    </div>
  )
}

function RecordRoleIntro({ mode, introSeen, onConfirm }) {
  const [expanded, setExpanded] = useState(false)

  if (mode !== 'COMPLETED') {
    return (
      <section className="r1-intro is-compact" aria-label="꼬미 안내">
        <SpeechRow speaker="KKOMI" image={KKOMI_ICON_IMAGE} name="꼬미" text={RECORD_INTRO.inProgress} />
      </section>
    )
  }

  if (introSeen && !expanded) {
    return (
      <button type="button" className="r1-intro-folded" onClick={() => setExpanded(true)}>
        <span aria-hidden="true">🐻</span> 이제 꼬미가 기록을 도와줘요
        <span className="r1-intro-more">펼치기</span>
      </button>
    )
  }

  return (
    <section className="r1-intro" aria-label="반달이와 꼬미 안내">
      <SpeechRow speaker="BANDALI" image={BANDALI_IMAGE} name="반달이" text={RECORD_INTRO.bandali} />
      <SpeechRow speaker="KKOMI" image={KKOMI_ICON_IMAGE} name="꼬미" text={RECORD_INTRO.kkomi} />
      <button
        type="button"
        className="r1-intro-confirm"
        onClick={() => {
          setExpanded(false)
          onConfirm()
        }}
      >
        {introSeen ? '접기' : '확인했어요'}
      </button>
    </section>
  )
}

export default RecordRoleIntro
