import Input from '../../../components/common/Input.jsx'
import { FormField } from './FormParts.jsx'

// 1. 목적
function PurposeField({ label, value, onChange }) {
  return (
    <FormField label={label} asLabel>
      <Input value={value} onChange={(event) => onChange(event.target.value)} />
    </FormField>
  )
}

export default PurposeField
