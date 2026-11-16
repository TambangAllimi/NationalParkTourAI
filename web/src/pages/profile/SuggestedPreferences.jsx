import { suggestionLabel } from './profileHelpers.js'
import { PROFILE_COPY } from './profileOptions.js'

/*
  지난 여행으로 계산한 추천 취향 ('추천' 배지)
  - 자동으로 저장하지 않아요. [넣기]를 누르면 고르는 중인 값(draft)에만 들어가요.
  - 이미 고른 값과 같은 추천은 숨겨요. 보여줄 게 없으면 이 영역 자체가 없어요.
*/
function SuggestedPreferences({ suggestions, onApply }) {
  if (!suggestions.length) return null
  return (
    <section className="r4-suggest" aria-labelledby="r4-suggest-title">
      <h3 className="r4-suggest-title" id="r4-suggest-title">
        {PROFILE_COPY.suggestTitle}
      </h3>
      <p className="r4-suggest-text">{PROFILE_COPY.suggestText}</p>
      <ul className="r4-suggest-list">
        {suggestions.map((suggestion) => (
          <li key={suggestion.id} className="r4-suggest-item">
            <span className="r4-suggest-badge">추천</span>
            <span className="r4-suggest-body">
              <strong>{suggestionLabel(suggestion)}</strong>
              <span>{suggestion.reason}</span>
            </span>
            <button type="button" className="r4-suggest-apply" onClick={() => onApply(suggestion)}>
              넣기
            </button>
          </li>
        ))}
      </ul>
    </section>
  )
}

export default SuggestedPreferences
