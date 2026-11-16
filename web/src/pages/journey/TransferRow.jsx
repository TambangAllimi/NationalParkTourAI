import { TRANSPORT_META } from './journeyOptions.js'

// 장소 사이 이동 (Figma Transfer 13:49): '│ 🚗 자차 · 60분'
function TransferRow({ leg }) {
  const meta = TRANSPORT_META[leg.transport]
  const label = meta ? `${meta.icon} ${meta.label}` : '이동'
  const time = leg.travelMin != null ? ` · ${leg.estimated ? '약 ' : ''}${leg.travelMin}분` : ''

  return (
    <p className="b1-transfer">
      <span className="b1-transfer-line" aria-hidden="true" />
      {label}
      {time}
    </p>
  )
}

export default TransferRow
