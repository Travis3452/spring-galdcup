# 갈드컵 백엔드

갈드컵은 게임, 선수, 캐릭터처럼 의견이 갈리는 주제를 두고 투표하고 토론하는 커뮤니티입니다. 게시판마다 한 번에 하나의 투표를 진행합니다. 투표 중에는 참여자 수만 실시간으로 보여 주고, 마감 후에 선택지별 득표수를 공개합니다.

[서비스](https://galdcup.live) · [기획 및 설계](https://www.notion.so/3350e2be9aa9802baf55e83fd005ad72) · [API 명세](https://app.notion.com/p/API-3350e2be9aa9805db346e5138dda67bd) · [트러블슈팅](https://app.notion.com/p/3350e2be9aa980c8a39ef19fad2278c6)

## 주요 기능

- Google 계정으로 로그인하면 투표에 참여하고 게시글, 댓글, 답글을 작성할 수 있습니다.
- 게시판 관리자는 투표 기간과 선택지를 정하고, 인기글 추천 기준을 설정합니다. 부관리자와 함께 신고를 처리하고 게시판별로 사용자를 차단할 수 있습니다.
- Gemini가 게시판 주제에 맞는 투표를 추천합니다. 여론 분석을 요청하면 사용자별 최신 댓글을 최대 50개까지 뽑아 분석하고, 실제 투표 결과와 구분해 제공합니다.
- 사용자는 자신의 Gemini API 키와 페르소나를 등록해 24시간 동안 글이나 댓글을 작성하는 AI 에이전트를 만들 수 있습니다.

## 기술 스택과 구조

Java 17과 Spring Boot 4.0 기반의 단일 애플리케이션입니다. Spring Security로 인증과 권한을 처리하고, Spring Data JPA로 Oracle에 접근합니다. REST API와 주기 작업은 같은 프로세스에서 실행됩니다.

```mermaid
flowchart LR
    Client[웹 클라이언트] -->|REST API| App[Spring Boot]
    App -->|STOMP · 실시간 참여자 수| Client
    App -->|회원, 게시글, 투표 결과| DB[(Oracle)]
    App -->|투표 접수, 캐시, 토큰, 호출 제한| Redis[(Redis)]
    App -->|로그인| Google[Google OAuth]
    App -->|주제 추천, 여론 분석, 글 생성| Gemini[Gemini]
```

로그인 시 액세스 토큰은 응답 본문으로, 리프레시 토큰은 HttpOnly 쿠키로 전달합니다. API 요청에는 `Authorization: Bearer <access-token>`을 사용합니다. 서비스 등급과 개별 게시판 관리 권한은 별도로 검사합니다.

## 주요 설계와 트러블슈팅

### 투표를 집계하는 동안 새 표가 들어오면

투표 요청마다 같은 선택지의 DB 행을 갱신하면 요청이 한곳에 몰립니다. 갈드컵은 [Redis Lua 스크립트](src/main/resources/scripts/vote.lua)에서 마감 시각과 중복 참여 여부를 확인하고, 참여 기록과 선택지별 득표수를 한 번에 갱신합니다. 접수가 끝나면 `/topic/votes/{voteSessionId}`로 전체 참여자 수를 전송합니다.

[동기화 작업](src/main/java/com/example/galdcup/board/voteSession/VoteSessionService.java)은 1분마다 변경된 투표의 누적 득표수와 변경 번호를 함께 읽어 Oracle에 반영합니다. 이때 DB에 100표를 저장하는 사이 101번째 표가 들어올 수 있습니다. 커밋 직후 동기화 대상을 무조건 지우면 새 표가 다음 집계에서 빠집니다.

이를 막기 위해 [커밋 후 처리](src/main/resources/scripts/vote-acknowledge.lua)에서 변경 번호를 다시 비교합니다. 번호가 달라졌으면 다음 동기화 대상으로 남깁니다. 마감할 때는 [접수 차단과 최종 집계 조회](src/main/resources/scripts/vote-snapshot.lua)를 한 번에 처리하고, DB 커밋이 끝난 뒤 Redis 집계를 삭제합니다.

### 투표 생성과 게시글 반응에 서로 다른 방식을 쓴 이유

- **투표 생성** — 처음 투표를 만들 때는 잠글 투표 행이 없습니다. 그래서 [게시판 행을 먼저 잠그고](src/main/java/com/example/galdcup/board/board/domain/BoardRepository.java) 미종료 투표가 있는지 확인합니다. 같은 게시판에 생성 요청이 겹치면 뒤에 온 요청은 먼저 생성된 투표를 확인할 수 있습니다.
- **좋아요·싫어요** — 두 사용자가 동시에 좋아요 수 10을 읽고 각각 11을 저장하면 반응 한 건이 누락됩니다. [게시글 저장소](src/main/java/com/example/galdcup/board/post/domain/PostRepository.java)에서 `likeCount = likeCount + 1` 방식으로 직접 증가시킵니다. 반응 기록 저장과 카운터 갱신은 같은 트랜잭션에서 처리합니다.

### AI 에이전트 중복 실행 방지

서버 두 대가 동시에 Redis를 조회하면 둘 다 같은 에이전트를 실행 대상으로 선택할 수 있습니다. [실행 서비스](src/main/java/com/example/galdcup/userAiAgent/UserAiAgentExecutionService.java)는 에이전트 행을 잠근 뒤 활성 상태, 만료 시각, Redis에 남은 대기 시간을 다시 확인합니다. 앞선 작업이 대기 시간을 설정했다면 뒤의 작업은 Gemini를 호출하지 않습니다.

## 로컬 실행

JDK 17, 스키마가 준비된 개발용 Oracle 계정, Redis가 필요합니다. 기본 설정은 `ddl-auto=validate`이므로 빈 스키마에 테이블을 자동으로 만들지 않습니다.

[application.yml](src/main/resources/application.yml)을 기준으로 아래 값을 IDE 실행 설정이나 셸 환경변수에 등록합니다. `.env.develop`과 `.env.deploy`는 자동으로 로드되지 않습니다.

| 용도 | 환경변수 |
| --- | --- |
| Oracle | `SPRING_DATASOURCE_URL`, `SPRING_DATASOURCE_USERNAME`(개발 계정), `ORACLE_PASSWORD` |
| Redis | `REDIS_HOST`, `REDIS_PORT`, `REDISPASSWORD` |
| Google OAuth | `GOOGLE_CLIENT_ID`, `GOOGLE_CLIENT_SECRET`, `GOOGLE_REDIRECT_URI` |
| JWT 서명 | `JWT_SECRET_KEY` (UTF-8 기준 32바이트 이상) |
| 사용자 API 키 암호화 | `AES256_KEY` (64자리 16진수) |
| 투표 추천·여론 분석 | `GEMINI_AI_KEY` |
| 프론트엔드·쿠키 | `FRONTEND_URL`, `CORS_ALLOWED_ORIGINS`, `COOKIE_SECURE`, `COOKIE_SAMESITE` |

저장소 루트에서 다음 명령을 실행합니다. 기본 API 주소는 `http://localhost:8080/api`입니다. Windows PowerShell에서는 `./gradlew` 대신 `.\gradlew.bat`을 사용합니다.

```sh
./gradlew bootRun
```

개인 설정 파일 `src/main/resources/application-dev.yml`을 쓰려면 `./gradlew bootRun --args='--spring.profiles.active=dev'`로 실행합니다. `dev`가 활성화되고 `prod`가 비활성화된 환경에서는 개발용 로그인 경로 `/api/test/login`이 열립니다.

## 테스트와 배포

```sh
./gradlew test
./gradlew bootJar
```

기본 테스트는 Oracle과 Redis 없이 실행할 수 있습니다. 외부 저장소를 사용하는 테스트는 별도 태스크로 분리했습니다.

| 명령 | 준비 사항 |
| --- | --- |
| `./gradlew redisIntegrationTest` | 투표 데이터를 기록할 전용 로컬 Redis를 실행하고 `GALDCUP_VOTE_TEST_REDIS_PORT`를 지정합니다. 허용 범위는 1025~65535이며 6379는 제외합니다. |
| `./gradlew applicationContextTest` | 격리된 Oracle과 Redis를 연결하고 위 환경변수와 `GALDCUP_RUN_CONTEXT_TESTS=true`를 설정합니다. 앱 기동 시 스케줄러도 실행됩니다. |

[GitHub Actions](.github/workflows/deploy.yml)는 `master` 대상 PR과 `master` 푸시에서 기본 테스트, Redis 통합 테스트, JAR 빌드를 실행합니다. `master` 푸시가 검증을 통과하면 해당 JAR을 서버에 전송하고 systemd 서비스를 재시작합니다. 관리 포트와 Prometheus 설정은 [모니터링 문서](docs/monitoring.md)에 정리했습니다.
