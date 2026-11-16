/*
  M-5 추천 근거 화면 문구 (Figma M-5_추천근거상세 2027:177)
  문구가 바뀌면 이 파일만 고치면 돼요.
*/
export const REASON_COPY = {
  headerTitle: '추천 근거',
  reasonTitle: '이 장소를 추천한 이유',
  detailTitle: '자세히 보면',
  kkomiMessage: '꼬미가 추천 이유를\n알려드릴게요!',
  // reasonStatus별 추천 이유가 없을 때 문구 (설계서: PENDING → 준비 중, FAILED → DB 필드 기반 기본 문구)
  pending: '추천 이유를 준비하고 있어요. 잠시 후 다시 확인해 주세요.',
  failed: '추천 이유를 만들지 못했어요. 아래 정보 출처에서 장소 정보를 확인해 주세요.',
  noSource: '이 장소는 아직 확인된 정보 출처가 없어요. 참고정보로만 봐 주세요.',
  basisTitle: '설명 기준',
  basisText: '기존 DB 장소 정보와 출처를 사용자 조건에 맞게 설명했어요. 새로운 사실을 만들지 않아요.',
  dummyLinkNote: '지금 원문 링크는 화면 확인용 예시 주소예요.',
}

// 출처 종류별 제목·버튼 문구 (B-1a 규칙: PLAN_A_OFFICIAL → 공식정보, 그 외 → 참고정보)
export function sourceCopy(source) {
  if (source === 'PLAN_A_OFFICIAL') {
    return { title: '정보 출처 · 공식정보', linkLabel: '공식자료 원문 보기' }
  }
  return { title: '정보 출처 · 참고정보', linkLabel: '자료 원문 보기' }
}
