package com.lyricfit.api.web;

import com.lyricfit.api.dto.Dtos.AlternativesRequest;
import com.lyricfit.api.dto.Dtos.AlternativesResponse;
import com.lyricfit.api.dto.Dtos.Candidate;
import com.lyricfit.api.dto.Dtos.LineResult;
import com.lyricfit.api.dto.Dtos.TranslateSectionRequest;
import com.lyricfit.api.error.ApiExceptionHandler.ApiException;
import com.lyricfit.api.pipeline.TranslationPipeline;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;

@RestController
@RequestMapping("/v1/translate")
@Tag(name = "2. 번안", description = "BE2 LLM 파이프라인을 감싸는 엔드포인트")
public class TranslateController {

    private static final Logger log = LoggerFactory.getLogger(TranslateController.class);

    /** 기능정의서 6장 1항: 섹션 상한 12줄 */
    private static final int MAX_SECTION_LINES = 12;
    private static final long SSE_TIMEOUT_MS = 180_000L;

    private final TranslationPipeline pipeline;
    private final ExecutorService sseExecutor;

    public TranslateController(TranslationPipeline pipeline, ExecutorService sseExecutor) {
        this.pipeline = pipeline;
        this.sseExecutor = sseExecutor;
    }

    /**
     * F-03 — 섹션 번안 생성 (SSE).
     *
     * 이벤트 종류:
     *   line_start { lineId }
     *   line_delta { lineId, chunk }
     *   line_done  { LineResult }
     *   line_error { lineId, code, message, retryable }
     *   done       {}
     */
    @Operation(
            summary = "섹션 번안 생성 · SSE (F-03)",
            description = """
                    ⚠ **이 엔드포인트는 SSE 라 아래 Try it out 으로는 제대로 안 보인다.**
                    `curl -N` 이나 브라우저 `EventSource` 로 확인할 것.

                    | 이벤트 | 페이로드 |
                    |---|---|
                    | `line_start` | `{ lineId }` |
                    | `line_delta` | `{ lineId, chunk }` |
                    | `line_done` | `{ id, en, syllables, target, match, uncertain, tokens }` |
                    | `line_error` | `{ lineId, code, message, retryable }` |
                    | `done` | `{}` |
                    | `stream_error` | `{ code, message, retryable }` |

                    - 섹션 상한 12줄. 초과 시 400 `SECTION_TOO_LONG`.
                    - **음절 불일치는 오류가 아니다.** `match: false` 로 정상 전달되며 자동 재생성하지 않는다.
                    - `line_error` 는 그 줄만 실패한 것이므로 스트림은 계속 흐른다 (F-10).
                    """)
    @PostMapping(value = "/section", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter translateSection(@Valid @RequestBody TranslateSectionRequest request) {
        if (request.lines().size() > MAX_SECTION_LINES) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "SECTION_TOO_LONG",
                    "섹션은 최대 " + MAX_SECTION_LINES + "줄까지 처리합니다", false);
        }

        SseEmitter emitter = new SseEmitter(SSE_TIMEOUT_MS);
        emitter.onTimeout(emitter::complete);
        emitter.onError(e -> log.warn("SSE 오류: {}", e.getMessage()));

        sseExecutor.execute(() -> {
            try {
                pipeline.translateSection(request, new SseLineSink(emitter));
                send(emitter, "done", Map.of());
                emitter.complete();
            } catch (Exception e) {
                log.error("섹션 번안 실패", e);
                // 스트림 자체를 에러로 끊지 않고, 클라이언트가 해석 가능한 이벤트로 끝낸다
                send(emitter, "stream_error",
                        Map.of("code", "STREAM_FAILED", "message", "생성이 중단되었습니다", "retryable", true));
                emitter.complete();
            }
        });

        return emitter;
    }

    /** F-04 — 줄별 대체 후보 3개, 음절 차이가 작은 순 */
    @Operation(
            summary = "줄별 대체 후보 (F-04)",
            description = """
                    `다른 표현` 버튼이 호출한다. 후보는 최대 3개, 음절 차이(`diff`)가 작은 순으로 정렬돼 있다.

                    불일치 후보도 버리지 않고 그대로 내려주니 프론트는 `7/8` 처럼 표시하면 된다.
                    `exclude` 에 현재 적용된 표현을 넣으면 같은 게 또 나오지 않는다.
                    """)
    @PostMapping("/alternatives")
    public AlternativesResponse alternatives(@Valid @RequestBody AlternativesRequest request) {
        List<Candidate> candidates = pipeline.generateAlternatives(request);
        List<Candidate> sorted = candidates.stream()
                .sorted(Comparator.comparingInt(Candidate::diff))
                .limit(3)
                .toList();
        return new AlternativesResponse(sorted);
    }

    private static void send(SseEmitter emitter, String event, Object data) {
        try {
            emitter.send(SseEmitter.event().name(event).data(data, MediaType.APPLICATION_JSON));
        } catch (IOException e) {
            // 클라이언트가 먼저 끊은 경우. 정상 상황이므로 로그만 남긴다.
            log.debug("SSE 전송 실패 (클라이언트 연결 종료 추정): {}", e.getMessage());
        }
    }

    /** 파이프라인의 콜백을 SSE 이벤트로 변환 */
    private record SseLineSink(SseEmitter emitter) implements TranslationPipeline.LineSink {

        @Override
        public void onLineStart(String lineId) {
            send(emitter, "line_start", Map.of("lineId", lineId));
        }

        @Override
        public void onLineDelta(String lineId, String chunk) {
            send(emitter, "line_delta", Map.of("lineId", lineId, "chunk", chunk));
        }

        @Override
        public void onLineDone(LineResult result) {
            send(emitter, "line_done", result);
        }

        @Override
        public void onLineError(String lineId, String code, String message, boolean retryable) {
            send(emitter, "line_error",
                    Map.of("lineId", lineId, "code", code, "message", message, "retryable", retryable));
        }
    }
}
