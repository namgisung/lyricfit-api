package com.lyricfit.api.web;

import com.lyricfit.api.dto.Dtos.Analysis;
import com.lyricfit.api.dto.Dtos.ParseRequest;
import com.lyricfit.api.dto.Dtos.ParseResponse;
import com.lyricfit.api.dto.Dtos.SyllableItem;
import com.lyricfit.api.dto.Dtos.SyllablesRequest;
import com.lyricfit.api.dto.Dtos.SyllablesResponse;
import com.lyricfit.api.engine.LyricEngine;
import com.lyricfit.api.error.ApiExceptionHandler.ApiException;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.ArrayList;
import java.util.List;

@RestController
@RequestMapping("/v1")
@Tag(name = "1. 가사 · 음절", description = "BE1 엔진을 감싸는 엔드포인트")
public class LyricController {

    /** 실시간 카운터 남용 방지. 프론트는 화면에 보이는 줄만 묶어서 보낸다. */
    private static final int MAX_SYLLABLE_ITEMS = 60;
    private static final int MAX_LYRIC_CHARS = 20_000;

    private final LyricEngine engine;

    public LyricController(LyricEngine engine) {
        this.engine = engine;
    }

    @Operation(
            summary = "가사 파싱 (F-01, F-02)",
            description = """
                    붙여넣은 가사를 섹션/줄로 분리하고 줄별 목표 음절 수를 계산한다.

                    빈 줄과 `[Verse]` 류 태그는 섹션 구분에만 쓰고 번안 대상에서 제외한다.
                    최대 20,000자.
                    """)
    @PostMapping("/parse")
    public ParseResponse parse(@Valid @RequestBody ParseRequest request) {
        if (request.text().length() > MAX_LYRIC_CHARS) {
            throw new ApiException(HttpStatus.PAYLOAD_TOO_LARGE, "LYRICS_TOO_LONG",
                    "가사가 너무 깁니다 (최대 " + MAX_LYRIC_CHARS + "자)", false);
        }
        return engine.parse(request.text());
    }

    /**
     * F-05 + F-06 + F-07 — 배치 음절 계산.
     * 프론트는 타이핑마다 호출하지 말고 200ms 디바운스 후 변경된 줄만 묶어 보낸다.
     */
    @Operation(
            summary = "음절 계산 · 배치 (F-05, F-06, F-07)",
            description = """
                    실시간 카운터의 데이터 소스. **한 번에 여러 줄을 보낸다.**

                    호출 규칙: 키 입력마다 부르지 말고 200ms 디바운스 후 변경된 줄만, 최대 60줄.

                    응답의 `tokens[].offset` 은 원문 안의 시작 인덱스라 그 위치만 굵게 칠하면
                    강세 표시(F-07)가 끝난다. `stressIndex` 가 `-1` 이면 강세 정보 없음.
                    `uncertain: true` 는 사전 외 단어 → 프론트에서 `?` 배지.
                    """)
    @PostMapping("/syllables")
    public SyllablesResponse syllables(@Valid @RequestBody SyllablesRequest request) {
        if (request.items().size() > MAX_SYLLABLE_ITEMS) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "TOO_MANY_ITEMS",
                    "한 번에 최대 " + MAX_SYLLABLE_ITEMS + "줄까지 계산합니다", false);
        }
        List<Analysis> results = new ArrayList<>(request.items().size());
        for (SyllableItem item : request.items()) {
            results.add(engine.analyze(item.id(), item.text()));
        }
        return new SyllablesResponse(results);
    }
}
