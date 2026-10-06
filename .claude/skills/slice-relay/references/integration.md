# 통합 절차

통합 담당(사용자 또는 이 스킬을 실행하는 메인 세션)만 수행한다. **사용자가 머지를 명시적으로 지시했을 때만** 실행하고, push는 하지 않는다. 각 단계가 실패하면 그 자리에서 멈추고 보고한다. 슬라이스 브랜치의 코드를 통합 담당이 고쳐서 넘기지 않는다(고칠 것이 있으면 해당 워크트리 세션에 돌려보낸다).

## 0. 전제

- 통합 브랜치: `feature/server-init` (메인 저장소 `D:\NationalParkTourAI`). 이후 develop PR은 사용자가 판단한다.
- 머지 순서: 의존받는 쪽 먼저. 기본 `ports → auth → session → engine → …` (slice-catalog의 "의존" 열 기준).
- 메인 작업 트리가 깨끗해야 한다(`git status --short` 비어 있음). `.claude` 변경이 남아 있으면 먼저 커밋할지 사용자에게 묻는다.
- Docker가 켜져 있어야 한다(`docker info`).

## 1. 슬라이스 하나 머지

```bash
cd /d/NationalParkTourAI
git merge --no-ff feature/server-{slice} -m "merge: {slice} 슬라이스 통합"
cd server && ./gradlew clean check
```

- 충돌이 나면 `git merge --abort`로 되돌리고 충돌 파일 목록을 보고한다. 핫스팟 파일 충돌은 예상된 경우가 많으니 어느 슬라이스의 어떤 변경인지 같이 적는다.
- check가 실패하면 머지 커밋은 남겨 두고(되돌리기는 사용자 결정) 실패 테스트와 원인 추정을 보고한다.

## 2. 통합 요청 반영 (머지 직후, 별도 커밋)

| 요청 종류 | 반영 위치 | 비고 |
|---|---|---|
| ErrorCode 추가 | `server/src/main/java/com/npjourney/common/exception/ErrorCode.java` | HTTP 상태·메시지를 Handoff에서 그대로 옮김 |
| 설정 키 추가 | `server/src/main/resources/application.yml` (+ `application-local.example.yml`) | 비밀값은 `${ENV:}` 형태, 기본값 금지 |
| jacoco 제외 목록 | `server/build.gradle`의 `coverageExcludes` | 삭제된 클래스의 제외 항목 정리 |
| 의존성 | `server/build.gradle` | 새 라이브러리는 사용자 확인 후에만 |
| 환경변수 키 | 저장소 루트 `.env.example` | 키 이름만, 값 없음. `.env`는 읽지 않는다 |
| ADR 색인 | `docs/adr/README.md` | 머지된 슬라이스의 `docs/adr/NNNN-*.md`마다 한 줄 |
| API 설계서·CSD·DB 문서 | `docs/api/…`, `docs/architecture/…` | **서버 PR과 분리**한 문서 PR. 이번 통합에서는 할 일로만 기록 |

반영 후 다시 `./gradlew clean check`. 커밋 메시지 예: `chore: {slice} 통합 요청 반영 (jacoco 제외 정리, ADR 색인)`.

## 3. 다른 워크트리 갱신

진행 중이거나 시작 전인 워크트리는 통합본을 받아야 새 계약(포트, 인증 방식)을 본다.

```bash
cd /d/npj-{other}
# 1) .claude 수동 수정이 남아 있으면 main과 비교한다. 출력이 없을 때만 되돌린다.
# 메인은 CRLF, 워크트리는 LF로 체크아웃되므로 줄바꿈 차이는 무시한다(안 그러면 모든 파일이 다르다고 나온다).
# 메인에만 있는 새 파일(Only in /d/NationalParkTourAI)과 메인에서 방금 커밋한 변경은 차이로 나와도 정상이다.
diff -rq --strip-trailing-cr /d/NationalParkTourAI/.claude .claude --exclude=settings.local.json
git reset -q HEAD -- .claude && git checkout -- .claude && git clean -fd -- .claude
# 2) 통합본 받기
git merge feature/server-init
```

- 워크트리에만 있는 내용(`Only in .claude`, 또는 메인 커밋으로 설명되지 않는 줄 차이)이 있으면 되돌리지 않고 사용자에게 보여 준다(어느 쪽이 맞는지는 사용자 결정). 파일 하나가 다르면 `diff --strip-trailing-cr`로 줄 단위 차이를 확인한다.
- 이미 커밋이 있는 슬라이스 브랜치에 통합본을 머지하다 충돌하면 abort하고 그 워크트리 세션에 넘긴다.

## 4. 새 워크트리

```bash
cd /d/NationalParkTourAI
git worktree add ../npj-{slice} -b feature/server-{slice} feature/server-init
```

새 터미널에서 JDK 21을 설정하고 `claude`를 새로 시작한다(스킬 목록은 세션 시작 때 읽힌다).

## 5. 끝난 워크트리 정리 (사용자 지시 시)

```bash
git worktree remove ../npj-{slice}      # 미커밋 변경이 있으면 실패한다 — 그대로 보고
git branch -d feature/server-{slice}    # 머지된 브랜치만 삭제된다
```

## 6. 통합 보고 형식

```
### 통합 결과
| 단계 | 커밋 | check | 비고 |
#### 반영한 통합 요청
#### 남은 할 일 (문서 PR, 팀 공지, 협의)
#### 워크트리 상태 (git worktree list)
```
