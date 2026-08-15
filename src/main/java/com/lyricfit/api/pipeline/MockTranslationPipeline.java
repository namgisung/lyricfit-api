package com.lyricfit.api.pipeline;

import com.lyricfit.api.dto.Dtos.AlternativesRequest;
import com.lyricfit.api.dto.Dtos.Analysis;
import com.lyricfit.api.dto.Dtos.Candidate;
import com.lyricfit.api.dto.Dtos.LineResult;
import com.lyricfit.api.dto.Dtos.TargetLine;
import com.lyricfit.api.dto.Dtos.TranslateSectionRequest;
import com.lyricfit.api.engine.LyricEngine;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * BE2 파이프라인이 나오기 전까지 프론트가 스트리밍 UI를 개발할 수 있게 하는 임시 구현.
 * 실제 LLM을 호출하지 않고 지연만 흉내 낸다.
 *
 * BE2 구현이 준비되면 application.yml 에서
 *   lyricfit.mock.pipeline: false
 */
@Service
@ConditionalOnProperty(name = "lyricfit.mock.pipeline", havingValue = "true", matchIfMissing = true)
public class MockTranslationPipeline implements TranslationPipeline {

    private static final String[] FILLERS = {
            "the night is falling down", "I hold on to the light",
            "we are running through the dark", "your voice is all I need",
            "nothing stays the same", "let it echo one more time"
    };

    private final LyricEngine engine;

    public MockTranslationPipeline(LyricEngine engine) {
        this.engine = engine;
    }

    @Override
    public void translateSection(TranslateSectionRequest request, LineSink sink) {
        int i = 0;
        for (TargetLine line : request.lines()) {
            sink.onLineStart(line.id());
            try {
                Thread.sleep(300); // LLM 지연 흉내
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return;
            }

            // 세 번째 줄마다 실패시켜서 프론트가 F-10 경로를 테스트할 수 있게 한다
            if (i > 0 && i % 3 == 0) {
                sink.onLineError(line.id(), "GENERATION_FAILED", "임시 파이프라인의 의도된 실패", true);
                i++;
                continue;
            }

            String en = FILLERS[i % FILLERS.length];
            sink.onLineDone(toResult(line, en));
            i++;
        }
    }

    @Override
    public List<Candidate> generateAlternatives(AlternativesRequest request) {
        List<Candidate> out = new ArrayList<>();
        List<String> exclude = request.exclude() == null ? List.of() : request.exclude();

        for (String filler : FILLERS) {
            if (out.size() == 3) {
                break;
            }
            if (exclude.contains(filler)) {
                continue;
            }
            Analysis a = engine.analyze(request.line().id(), filler);
            int target = request.line().target();
            out.add(new Candidate(filler, a.count(), target, Math.abs(a.count() - target), a.tokens()));
        }

        out.sort(Comparator.comparingInt(Candidate::diff));
        return out;
    }

    private LineResult toResult(TargetLine line, String en) {
        Analysis a = engine.analyze(line.id(), en);
        return new LineResult(
                line.id(), en, a.count(), line.target(),
                a.count() == line.target(), a.uncertain(), a.tokens()
        );
    }
}
