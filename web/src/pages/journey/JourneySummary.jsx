import { DURATION_LABELS, REGION_META } from './journeyOptions.js'

// Journey 제목 + '내장산국립공원 · 정읍 당일 여행'
function JourneySummary({ title, region, durationType }) {
  const regionMeta = REGION_META[region]
  const place = regionMeta ? `${regionMeta.park} · ${regionMeta.area}` : region

  return (
    <section className="b1-summary">
      <h1 className="b1-summary-title">{title}</h1>
      <p className="b1-summary-route">
        {place} {DURATION_LABELS[durationType] ?? ''}
      </p>
    </section>
  )
}

export default JourneySummary
