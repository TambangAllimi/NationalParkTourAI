# ADR-0062: 편집 후 Step E 는 추가·교체된 항목만 itemId 키로 다시 만들고, 오래된 실행은 편집 이력 가드와 최신 편집 우선으로 무시한다

**날짜**: 2026-10-15
**상태**: proposed
**결정자**: ② 백엔드 코어(김채현), Architect

## 맥락 (Context)

`JourneyService.updateReasons` 는 seqNo 를 키로 쓴다. 편집이 seqNo 를 다시 매기면 아직 실행 중이던 생성 직후 Step E 의 결과가 다른 장소에 저장될 수 있다. 편집 후 Step E 끼리도 겹칠 수 있다. 변경 없는 항목의 `recommendReason` 은 보존하고 변경된 항목만 다시 생성해야 한다. `ReasonGeneration` 포트와 `JourneyCreatedEvent`·기존 러너 테스트는 바꿀 수 없다.

## 결정 (Decision)

(a) REPLACE 는 새 행(새 itemId)으로 만들어 itemId 가 장소 인스턴스와 1:1 이 되게 한다. (b) 편집 이력이 있는 Journey 에는 seqNo 키 `updateReasons`·`failReasons` 가 결과를 반영하지 않는다. (c) 편집 후 결과는 itemId 키 `applyEditedReasons` 로 저장하고 대상은 ADD·REPLACE 새 행(+ 편집 전 PENDING·FAILED 이면 이유 NULL 항목)뿐이다. (d) 같은 Journey 의 이전 편집 실행은 최신 편집의 리비전과 다르면 결과를 폐기한다. 상태는 `restartReasonGeneration()` 으로 PENDING 으로 되돌리고, 어떤 실패도 응답(200)에 영향을 주지 않는다.

## 검토한 대안 (Alternatives Considered)

### 대안 1: 편집이 진행 중인 Step E 를 기다리거나 PENDING 동안 편집을 거절
- **장점**: 경합이 원천 차단된다.
- **단점**: 생성 직후 수십 초 편집 불가, PENDING 고착 시 영구 차단, API 계약에 없는 오류.
- **채택하지 않은 이유**: 사용성·계약 위반.

### 대안 2: 편집 후 항상 모든 항목의 이유를 덮어쓰기
- **장점**: 상태가 단순하고 경합 결과가 마지막 실행으로 수렴한다.
- **단점**: 변경 없는 항목까지 LLM 비용이 들고, 느린 이전 실행이 나중에 도착하면 틀린 결과가 남을 수 있다.
- **채택하지 않은 이유**: "변경 항목만 재생성, 나머지 보존" 요구 위반.

### 대안 3: `journey.reason_revision` 컬럼 + 이벤트에 리비전 전달
- **장점**: 인스턴스·재시작에 강하다.
- **단점**: Flyway 와 `JourneyCreatedEvent`(고정 구성요소) 변경이 필요하다.
- **채택하지 않은 이유**: 범위 초과(YAGNI). 다중 인스턴스 전환 시 edit_log 최댓값 비교로 대체 가능.

### 대안 4: 생성 직후 러너의 호출부를 itemId 키로 변경
- **장점**: 가드 없이 일관된 키.
- **단점**: 기존 `updateReasons(journeyId, Map<Integer,String>)` 계약과 그 테스트를 깨뜨린다.
- **채택하지 않은 이유**: 기존 계약 변경 금지.

## 결과 (Consequences)

### 긍정적 효과
- 이유가 다른 장소에 붙는 일이 구조적으로 불가능하다(행 키 = 장소 인스턴스).
- 유지 항목의 이유가 보존되고 LLM 호출은 편집당 1회다.

### 부정적 효과
- REPLACE 마다 itemId 가 바뀐다(화면은 응답으로 갱신해야 한다).
- 편집된 Journey 의 생성 직후 Step E 결과는 버려지고(LLM 호출 낭비) 편집 후 실행이 보충한다.
- PENDING 중에도 일부 항목은 이유가 있다(문서의 "PENDING 이면 전부 null" 과 다름).

### 리스크
- 최신 편집 레지스트리는 인메모리라 재시작·다중 인스턴스에서 무효다(PENDING 고착과 함께 후속 정리).
