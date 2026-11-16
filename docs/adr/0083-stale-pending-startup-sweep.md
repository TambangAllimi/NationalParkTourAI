# ADR-0083: 서버 기동 시 5분보다 오래 PENDING 인 Journey 는 FAILED 로 정리한다

**날짜**: 2026-10-18
**상태**: proposed
**결정자**: ② 백엔드 코어(김채현), Architect

## 맥락 (Context)
Step E 는 인메모리 실행기라 서버가 재시작되면 실행 중이던 작업이 사라져 reason_status 가 PENDING 으로 남는다(ADR-0052). 화면은 "준비 중"에서 멈춘다.

## 결정 (Decision)
`ApplicationReadyEvent` 때 1회, `updated_at` 이 `STALE_PENDING_MIN`(5분)보다 오래된 PENDING Journey 를 기존 `failEditedReasons` 경로로 FAILED 로 바꾸고 `reason_generation_failed`(`cause=STALE_PENDING`) 1행을 남긴다. 시계는 기존 `Clock` 빈을 주입한다. 항목 추천 이유와 인메모리 최신 편집 레지스트리는 건드리지 않는다.

## 검토한 대안 (Alternatives Considered)
### 대안 1: 재시작 후 Step E 재실행
- **단점**: LLM 비용·순서 복잡도, 범위 밖(서버 재시작 후 재처리는 이전 슬라이스에서 제외).
### 대안 2: 주기 스케줄러
- **단점**: 새 스케줄링 설정이 필요하고 요구는 기동 시 1회다.

## 결과 (Consequences)
### 긍정적 효과
- 고착 상태가 FAILED 로 드러나 화면이 기본 문구로 전환된다.
### 부정적 효과
- 운영 중 영구 PENDING 은 다음 재시작까지 남는다.
### 리스크
- cutoff(앱 시계)와 updated_at(DB 시계)의 오차.
