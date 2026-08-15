package com.lyricfit.api.engine;

import com.lyricfit.api.dto.Dtos.Analysis;
import com.lyricfit.api.dto.Dtos.ParseResponse;
import com.lyricfit.api.dto.Dtos.ParsedLine;
import com.lyricfit.api.dto.Dtos.ParsedSection;
import com.lyricfit.api.dto.Dtos.Token;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;

/**
 * BE1 엔진이 나오기 전까지 API/프론트를 굴리기 위한 임시 구현.
 * CMUdict를 쓰지 않는 근사치이므로 영어는 항상 uncertain=true 로 표시한다.
 *
 * BE1의 진짜 구현이 준비되면 application.yml 에서
 *   lyricfit.mock.engine: false
 * 로 바꾸면 이 빈은 등록되지 않는다.
 */
@Service
@ConditionalOnProperty(name = "lyricfit.mock.engine", havingValue = "true", matchIfMissing = true)
public class MockLyricEngine implements LyricEngine {

    private static final char HANGUL_START = '\uAC00';
    private static final char HANGUL_END = '\uD7A3';

    @Override
    public ParseResponse parse(String rawText) {
        List<ParsedSection> sections = new ArrayList<>();
        List<ParsedLine> buffer = new ArrayList<>();
        String currentTag = "Section";
        int sectionSeq = 1;
        int lineSeq = 0;

        for (String raw : rawText.split("\\R")) {
            String line = raw.strip();

            // 빈 줄 = 섹션 경계 (기능정의서 F-01)
            if (line.isEmpty()) {
                if (!buffer.isEmpty()) {
                    sections.add(new ParsedSection("s" + sectionSeq++, currentTag, List.copyOf(buffer)));
                    buffer.clear();
                    currentTag = "Section";
                }
                continue;
            }

            // [Verse] 류 태그 = 섹션 구분용이며 번안 대상이 아니다
            if (line.startsWith("[") && line.endsWith("]")) {
                if (!buffer.isEmpty()) {
                    sections.add(new ParsedSection("s" + sectionSeq++, currentTag, List.copyOf(buffer)));
                    buffer.clear();
                }
                currentTag = line.substring(1, line.length() - 1).strip();
                continue;
            }

            Analysis a = analyze("l" + lineSeq, line);
            buffer.add(new ParsedLine("l" + lineSeq, lineSeq, line, a.count(), a.uncertain()));
            lineSeq++;
        }

        if (!buffer.isEmpty()) {
            sections.add(new ParsedSection("s" + sectionSeq, currentTag, List.copyOf(buffer)));
        }
        return new ParseResponse(sections);
    }

    @Override
    public Analysis analyze(String id, String text) {
        if (text == null || text.isBlank()) {
            return new Analysis(id, 0, false, List.of());
        }

        List<Token> tokens = new ArrayList<>();
        int total = 0;
        boolean uncertain = false;

        int i = 0;
        while (i < text.length()) {
            if (Character.isWhitespace(text.charAt(i))) {
                i++;
                continue;
            }
            int start = i;
            while (i < text.length() && !Character.isWhitespace(text.charAt(i))) {
                i++;
            }
            String word = text.substring(start, i);

            int hangul = countHangul(word);
            int syllables;
            boolean tokenUncertain;

            if (hangul > 0) {
                // 한글 블록 1개 = 1음절 (기능정의서 5장)
                syllables = hangul;
                tokenUncertain = hasNonHangulLetters(word);
                syllables += tokenUncertain ? countVowelGroups(word) : 0;
            } else {
                syllables = countVowelGroups(word);
                // 목 구현이라 CMUdict 없음 → 영어는 언제나 근사치
                tokenUncertain = true;
                if (syllables == 0) {
                    syllables = 1;
                }
            }

            uncertain |= tokenUncertain;
            total += syllables;
            tokens.add(new Token(word, start, syllables, tokenUncertain ? -1 : 0));
        }

        return new Analysis(id, total, uncertain, tokens);
    }

    private int countHangul(String s) {
        int n = 0;
        for (char c : s.toCharArray()) {
            if (c >= HANGUL_START && c <= HANGUL_END) {
                n++;
            }
        }
        return n;
    }

    private boolean hasNonHangulLetters(String s) {
        for (char c : s.toCharArray()) {
            boolean hangul = c >= HANGUL_START && c <= HANGUL_END;
            if (!hangul && Character.isLetterOrDigit(c)) {
                return true;
            }
        }
        return false;
    }

    /** 모음 묶음 근사 — BE1의 CMUdict 구현으로 대체될 자리 */
    private int countVowelGroups(String word) {
        String w = word.toLowerCase().replaceAll("[^a-z]", "");
        if (w.isEmpty()) {
            return 0;
        }
        int count = 0;
        boolean prevVowel = false;
        for (char c : w.toCharArray()) {
            boolean vowel = "aeiouy".indexOf(c) >= 0;
            if (vowel && !prevVowel) {
                count++;
            }
            prevVowel = vowel;
        }
        if (w.endsWith("e") && count > 1) {
            count--;
        }
        return Math.max(count, 1);
    }
}
