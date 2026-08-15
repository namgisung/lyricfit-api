# LyricFit API (BE3)

가사 번안 도구의 HTTP 레이어. 서버는 **완전 무상태**다.
로그인·영구 저장이 MVP 제외 범위이므로 세션도 DB도 없다.
되돌리기(F-08)와 전체 복사(F-09)는 서버를 거치지 않고 프론트 로컬 상태로 처리한다.

## 지금 바로 실행

```bash
./mvnw spring-boot:run     # 또는 mvn spring-boot:run
curl localhost:8080/actuator/health
```

BE1·BE2 구현이 없어도 목(mock)으로 전 경로가 동작한다.
실제 구현이 붙으면 `MOCK_ENGINE=false`, `MOCK_PIPELINE=false`로 끄면 된다.

---

## 1. 엔드포인트

### `POST /v1/parse` — F-01, F-02

```json
// req
{ "text": "[Verse 1]\n밤하늘에\n별이 빛나고" }

// res
{ "sections": [
  { "id": "s1", "tag": "Verse 1", "lines": [
    { "id": "l0", "index": 0, "ko": "밤하늘에", "targetSyllables": 4, "uncertain": false }
  ]}
]}
```

빈 줄과 `[...]` 태그는 섹션 구분에만 쓰고 번안 대상에서 제외한다.

### `POST /v1/syllables` — F-05, F-06, F-07

실시간 카운터의 데이터 소스. **배치 요청이다.**

```json
// req
{ "items": [{ "id": "l0", "text": "The night sky is filled" }] }

// res
{ "results": [{
  "id": "l0", "count": 6, "uncertain": false,
  "tokens": [{ "text": "filled", "offset": 17, "syllables": 2, "stressIndex": 0 }]
}]}
```

`offset`은 원문 문자열 내 시작 인덱스라서 프론트가 그 위치만 굵게 칠하면 F-07이 끝난다.
`stressIndex`는 토큰 내 주강세 음절 순번, 강세 정보가 없으면 `-1`.

> **프론트 호출 규칙:** 키 입력마다 부르지 말 것. 200ms 디바운스 + 변경된 줄만, 한 번에 최대 60줄.

### `POST /v1/translate/section` — F-03 (SSE)

`Content-Type: text/event-stream`. 섹션 상한 12줄.

| 이벤트 | 페이로드 |
|---|---|
| `line_start` | `{ lineId }` |
| `line_delta` | `{ lineId, chunk }` |
| `line_done` | `{ id, en, syllables, target, match, uncertain, tokens }` |
| `line_error` | `{ lineId, code, message, retryable }` |
| `done` | `{}` |
| `stream_error` | `{ code, message, retryable }` |

**핵심:** 음절 불일치는 오류가 아니다. `match: false`로 정상 전달되고, 자동 재생성하지 않는다(6장 4항).
`line_error`는 그 줄만 실패한 것이므로 스트림은 계속 흐른다(F-10).

### `POST /v1/translate/alternatives` — F-04

```json
// req
{ "line": { "id": "l1", "ko": "별이 빛나고", "target": 6 },
  "sectionContext": [ /* 같은 섹션의 다른 줄들 */ ],
  "exclude": ["is filled with stars"] }

// res — diff 오름차순, 최대 3개
{ "candidates": [{ "en": "...", "syllables": 6, "target": 6, "diff": 0, "tokens": [] }] }
```

불일치 후보도 버리지 않고 `7/8` 표시용으로 그대로 내려준다(6장 6항).

### 오류 포맷 (전 엔드포인트 공통)

```json
{ "error": { "code": "SECTION_TOO_LONG", "message": "...", "retryable": false } }
```

---

## 2. 팀 인터페이스

BE3가 확정해야 할 진짜 산출물은 아래 두 인터페이스다. 이것만 합의되면 셋이 병렬로 작업할 수 있다.

### BE1 → `engine/LyricEngine.java`

```java
ParseResponse parse(String rawText);
Analysis analyze(String id, String text);
```

- `analyze()`는 **예외를 던지지 않는다.** 계산 불가는 `uncertain=true`로 표현한다(5장).
- CMUdict는 빈 생성 시 1회만 로드. 요청마다 파일을 읽으면 실시간 카운터가 죽는다.
- `analyze()`가 가장 뜨거운 경로다. 목표 1ms 이하.
- CMUdict 음절 수 = 숫자(0/1/2)가 붙은 음소 개수, 주강세 = 숫자 `1`이 붙은 음소의 순번.

### BE2 → `pipeline/TranslationPipeline.java`

```java
void translateSection(TranslateSectionRequest req, LineSink sink);
List<Candidate> generateAlternatives(AlternativesRequest req);
```

- 반환값이 아니라 `sink`로 줄마다 밀어 넣는다. SSE인지 WebSocket인지 몰라도 된다.
- 한 줄 실패는 `sink.onLineError()`. **예외를 던져 전체를 중단시키지 말 것.**
- 프롬프트에 섹션 전체를 문맥으로 넣되, 응답은 줄 단위로 파싱해서 흘려보낸다.

---

## 3. 배포

### 필수 확인

- **PORT 환경변수 주입** — `server.port: ${PORT:8080}`. 하드코딩하면 대부분의 PaaS에서 안 뜬다.
- **async timeout** — `spring.mvc.async.request-timeout: 180000`. 기본값이 짧아서 SSE가 중간에 끊긴다.
- **LLM 키는 서버 환경변수만.** 프론트에서 직접 호출하는 구조로 새면 발표 후에도 키가 살아있다.
- **CORS는 도메인 화이트리스트.** `*` 금지.
- **JVM 메모리** — 512MB 인스턴스면 `-XX:MaxRAMPercentage=70 -XX:+UseSerialGC`. Dockerfile에 이미 반영.

### 발표 전 체크리스트

- [ ] 무료 인스턴스는 15분 무활동 시 슬립 → 콜드스타트 60~90초. 발표 30분 전부터 5분 간격 핑.
- [ ] LLM 지연 대비 — 데모용 섹션은 4~6줄로 짧게.
- [ ] BE1에게 데모 영상 백업 녹화 요청 (발표 자료 담당이니 자연스럽다).
- [ ] 레이트 리밋 — IP당 분당 20회 정도. 데모 중 키 소진 방지.

---

## 4. 남은 작업 (BE3)

1. 레이트 리밋 필터 (Bucket4j 또는 간단한 인메모리 카운터)
2. 요청 ID + 지연시간 로깅 (LLM 호출이 느린 건지 엔진이 느린 건지 구분되어야 함)
3. `springdoc-openapi` 붙여서 `/swagger-ui.html` 노출 → 프론트가 계약 문서 대신 보게
4. GitHub Actions → 배포 자동화
