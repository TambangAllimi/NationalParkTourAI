import { REASON_COPY, sourceCopy } from './reasonCopy.js'

/*
  정보 출처 카드
  출처마다: 출처명 · 기관명 · 설명 · [공식자료 원문 보기 ↗]
  원문 보기는 외부 원문 링크라서 새 탭으로 열어요. (target="_blank" rel="noreferrer")
  url이 없으면 버튼 대신 '원문 링크 준비 중'을 보여줘요.

  props
  - source: 장소의 DataSource 코드 (공식정보/참고정보 제목·버튼 문구용)
  - sources: [{ title, organization, description, url }]
  - exampleLinks: mock 예시 주소면 true → '예시 주소예요' 안내 (실제 서버 sourceUrl이면 false)
*/
function SourceCard({ source, sources, exampleLinks = true }) {
  const copy = sourceCopy(source)

  return (
    <section className="m5-card m5-source" aria-labelledby="m5-source-title">
      <div className="m5-source-header">
        <span className="m5-source-icon" aria-hidden="true">
          📄
        </span>
        <h2 id="m5-source-title" className="m5-card-title">
          {copy.title}
        </h2>
        {/* TODO(디자인 자산): Figma 'NATIONAL PARKS' 산·나무 일러스트 자리. 이미지가 생기면 여기에 넣어요. */}
      </div>

      {sources.length === 0 ? (
        <p className="m5-source-empty">{REASON_COPY.noSource}</p>
      ) : (
        <ul className="m5-source-list">
          {sources.map((item) => (
            <li key={`${item.title}-${item.url}`} className="m5-source-item">
              <strong className="m5-source-name">{item.title}</strong>
              {item.organization && <span className="m5-source-org">{item.organization}</span>}
              {item.description && <p className="m5-source-desc">{item.description}</p>}
              {item.url ? (
                <a className="m5-source-link" href={item.url} target="_blank" rel="noreferrer">
                  {copy.linkLabel}
                  <span aria-hidden="true"> ↗</span>
                  <span className="m5-sr-only"> (새 탭에서 열림)</span>
                </a>
              ) : (
                <span className="m5-source-link is-disabled">원문 링크 준비 중</span>
              )}
            </li>
          ))}
        </ul>
      )}
      {/* TODO: 실제 원문 URL(journey_item.sourceUrl)이 들어오면 이 안내는 지워요. */}
      {exampleLinks && sources.some((item) => item.url) && <p className="m5-source-note">{REASON_COPY.dummyLinkNote}</p>}
    </section>
  )
}

export default SourceCard
