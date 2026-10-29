import Input from '../../../components/common/Input.jsx'
import { FormField, ChoiceGroup } from './FormParts.jsx'
import { TRANSPORT_OPTIONS } from '../discoverOptions.js'

/*
  출발지·이동수단 영역
  이동수단은 자차 / 대중교통 두 가지예요. (단체버스는 삭제된 기능)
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
