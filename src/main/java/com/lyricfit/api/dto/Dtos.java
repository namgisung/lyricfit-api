package com.lyricfit.api.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.util.List;

/**
 * LyricFit API 계약(contract).
 * FE / BE1(엔진) / BE2(LLM 파이프라인)가 공유하는 단일 정의.
 * 여기를 바꾸면 세 명 모두에게 알릴 것.
 */
public final class Dtos {

    private Dtos() {}

    // ---------- 공통 ----------

    /**
     * 음절 계산 최소 단위.
     * offset      = 원문 문자열 안에서의 시작 인덱스 (프론트가 강세를 굵게 칠할 때 사용)
     * stressIndex = 이 토큰 안에서 주강세가 붙는 음절 순번, 없으면 -1
     */
    public record Token(String text, int offset, int syllables, int stressIndex) {}

    /**
     * uncertain = 사전 외 단어 / 숫자 / 기호 → 프론트에서 `?` 배지 (기능정의서 5장)
     */
    public record Analysis(String id, int count, boolean uncertain, List<Token> tokens) {}

    // ---------- F-01, F-02: 가사 파싱 ----------

    public record ParseRequest(@NotBlank String text) {}

    public record ParsedLine(String id, int index, String ko, int targetSyllables, boolean uncertain) {}

    public record ParsedSection(String id, String tag, List<ParsedLine> lines) {}

    public record ParseResponse(List<ParsedSection> sections) {}

    // ---------- F-05, F-06, F-07: 실시간 음절 카운터 + 강세 ----------

    public record SyllableItem(@NotBlank String id, String text) {}

    public record SyllablesRequest(@NotNull List<SyllableItem> items) {}

    public record SyllablesResponse(List<Analysis> results) {}

    // ---------- F-03: 섹션 번안 생성 ----------

    public record TargetLine(@NotBlank String id, @NotBlank String ko, int target) {}

    public record TranslateSectionRequest(
            String sectionId,
            String sectionTag,      // "Verse", "Chorus" ... 문맥 힌트
            String songTitle,       // 선택
            @NotNull List<TargetLine> lines
    ) {}

    /** 스트림으로 흘러나가는 한 줄의 최종 결과 */
    public record LineResult(
            String id,
            String en,
            int syllables,
            int target,
            boolean match,
            boolean uncertain,
            List<Token> tokens
    ) {}

    // ---------- F-04: 줄별 대체 후보 ----------

    public record AlternativesRequest(
            @NotNull TargetLine line,
            List<TargetLine> sectionContext,
            List<String> exclude     // 이미 본 표현은 빼고 생성
    ) {}

    /** diff = |syllables - target|. 서버가 오름차순 정렬해서 내려준다 (기능정의서 6장 6항) */
    public record Candidate(String en, int syllables, int target, int diff, List<Token> tokens) {}

    public record AlternativesResponse(List<Candidate> candidates) {}
}
