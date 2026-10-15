import Chip from '../../components/common/Chip.jsx'

// 1박 2일 일자 선택. dates: ['2026-10-24', '2026-10-25']
// Figma에 아직 없는 부분이라 공통 Chip으로 최소 구현했어요.
function DaySelector({ dates, value, onChange }) {
  return (
    <div className="b1-days" role="group" aria-label="일자 선택">
      {dates.map((date, index) => {
        const dayNo = index + 1
        return (
          <Chip key={date} selected={value === dayNo} onClick={() => onChange(dayNo)}>
            {dayNo}일차 · {Number(date.slice(5, 7))}/{Number(date.slice(8, 10))}
          </Chip>
        )
      })}
    </div>
  )
}

export default DaySelector
