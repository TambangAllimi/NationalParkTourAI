import LocalContentCard from './LocalContentCard.jsx'

// B-2 콘텐츠 목록. contents 배열을 map으로 그려요.
function LocalContentList({ contents, addedIds, onSelect }) {
  if (contents.length === 0) {
    return (
      <p className="b2-empty">
        조건에 맞는 콘텐츠가 없어요. 필터를 하나 꺼 보거나 다른 카테고리를 골라 보세요.
      </p>
    )
  }

  return (
    <ul className="b2-list">
      {contents.map((content) => (
        <li key={content.poiId}>
          <LocalContentCard
            content={content}
            isAdded={addedIds.includes(content.poiId)}
            onSelect={onSelect}
          />
        </li>
      ))}
    </ul>
  )
}

export default LocalContentList
