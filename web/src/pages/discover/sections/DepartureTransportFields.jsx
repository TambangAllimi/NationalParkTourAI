import Input from '../../../components/common/Input.jsx'
import { FormField, ChoiceGroup } from './FormParts.jsx'
import { TRANSPORT_OPTIONS } from '../discoverOptions.js'

/*
  출발지·이동수단 영역
  이동수단 '단체버스'는 선택만 돼요. 집결 장소·탑승 인원 등 하위 입력(D-3c)은 보류예요.
*/

// 4. 출발지
// TODO: 지금은 글자만 입력해요. 좌표(departureLat/Lng)는 지도 API 결정 후 연결해요.
export function DepartureField({ label, value, onChange }) {
  return (
    <FormField label={label} asLabel>
      <Input value={value} onChange={(event) => onChange(event.target.value)} />
    </FormField>
  )
}

// 7. 이동수단
export function TransportField({ label, value, onChange }) {
  return (
    <FormField label={label}>
      <ChoiceGroup label={label} options={TRANSPORT_OPTIONS} value={value} onChange={onChange} />
    </FormField>
  )
}
