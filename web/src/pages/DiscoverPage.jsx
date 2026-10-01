import Chip from '../components/common/Chip.jsx'
import Input from '../components/common/Input.jsx'
import Card from '../components/common/Card.jsx'
import Badge from '../components/common/Badge.jsx'
import Header from '../components/common/Header.jsx'
import TabBar from '../components/common/TabBar.jsx'

function DiscoverPage() {
  return (
    <div>
      <Header title="여행 조건 입력" />

      <main style={{ padding: '20px' }}>
        <Badge>오늘의 추천</Badge>

        <h1>D-3 조건 입력</h1>

        <div>
          <Chip>혼자</Chip>
          <Chip>친구</Chip>
          <Chip selected>단체</Chip>
        </div>

        <div style={{ marginTop: '20px', width: '350px' }}>
          <Input placeholder="내장산국립공원" />
        </div>

        <div style={{ marginTop: '20px', width: '350px' }}>
          <Card
            title="지난 여행에서 저장한 취향을 불러왔어요."
            description="이번 여행에 맞게 바꿀 수 있어요."
          />
        </div>
      </main>

      <TabBar activeTab="home" />
    </div>
  )
}

export default DiscoverPage