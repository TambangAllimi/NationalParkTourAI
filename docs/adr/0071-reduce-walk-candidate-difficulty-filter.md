# ADR-0071: REDUCE_WALK 는 엔진 입력(walkLevel)이 아니라 후보 난이도 필터로 효과를 낸다

**날짜**: 2026-10-15
**상태**: proposed
**결정자**: ② 백엔드 코어(김채현), Architect

## 맥락 (Context)

TODO-01 6주차는 "REDUCE_WALK: walkLevel 한 단계 하향"을 정했으나 `JourneyEngine` 은 `walkLevel` 을 읽지 않고(AC-L2 가 고정) 보행 수준은 Step B(③)의 난이도 필터(`WalkLevel.allowedDifficulties`)로만 소비된다. 포트·엔티티는 바꿀 수 없다.

## 결정 (Decision)

`ReplanIntentResolver` 가 `walkLevel` 을 한 단계 낮추고, 같은 `allowedDifficulties()` 로 `PlanInputDto.candidates` 를 거른다(`difficulty == null` 은 통과). 엔진은 바뀌지 않는다.

## 검토한 대안 (Alternatives Considered)

### 대안 1: 엔진이 walkLevel 로 난이도를 걸러내도록 변경
- **장점**: 입력만으로 의미가 완결된다.
- **단점**: 기존 엔진 계약·AC-L2 와 충돌하고 ③의 필터와 책임이 겹친다.
- **채택하지 않은 이유**: 호환 경계 위반.

### 대안 2: REDUCE_WALK 를 체력 한 단계 하향(staminaLevel)으로 구현
- **장점**: 세션이 EASY 일 때도 결과가 바뀐다.
- **단점**: 체력은 프로필 속성이라 "걷기 줄이기"와 의미가 다르다.
- **채택하지 않은 이유**: 팀 확인 전 범위 밖(7.4 #7).

## 결과 (Consequences)

### 긍정적 효과
- ③과 같은 기준 함수를 쓰므로 의미가 일치하고 엔진·포트 변경이 없다.

### 부정적 효과
- 세션 보행 수준이 EASY 이면 REDUCE_WALK 가 결과를 바꾸지 못한다(UI 안내 필요).

### 리스크
- ③이 난이도 필터 기준을 바꾸면 resolver 의 필터와 어긋날 수 있다 → 같은 `allowedDifficulties()` 를 쓰는 것으로 완화.
