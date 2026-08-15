package com.lyricfit.api.pipeline;

import com.lyricfit.api.dto.Dtos.AlternativesRequest;
import com.lyricfit.api.dto.Dtos.Candidate;
import com.lyricfit.api.dto.Dtos.LineResult;
import com.lyricfit.api.dto.Dtos.TranslateSectionRequest;

import java.util.List;

/**
 * ★ BE2(LLM 번안 파이프라인) 담당 인터페이스 ★
 *
 * 구현 시 지켜야 할 계약:
 *  - translateSection()은 반환값이 없다. 줄이 완성될 때마다 sink 로 밀어 넣는다.
 *    (기능정의서 6장 2항: 응답을 줄 단위로 스트리밍 표시)
 *  - 한 줄이 실패해도 예외를 던져 전체를 중단시키지 말 것.
 *    sink.onLineError() 로 그 줄만 보고하고 다음 줄로 넘어간다. (F-10)
 *  - 음절 불일치는 실패가 아니다. match=false 로 그대로 내보낸다. 자동 재생성 금지. (6장 4항)
 *  - 섹션 상한 12줄. 초과 요청은 API 레이어에서 이미 걸러진다.
 */
public interface TranslationPipeline {

    /** F-03: 섹션 전체 문맥으로 번안 생성, 줄 단위 스트리밍 */
    void translateSection(TranslateSectionRequest request, LineSink sink);

    /** F-04: 한 줄의 대체 후보. 정렬은 API 레이어에서 diff 오름차순으로 처리한다. */
    List<Candidate> generateAlternatives(AlternativesRequest request);

    /**
     * 파이프라인 → API 레이어로 결과를 밀어 넣는 통로.
     * 구현체는 이 인터페이스가 SSE인지 WebSocket인지 알 필요가 없다.
     */
    interface LineSink {

        /** 이 줄 생성 시작 (프론트의 줄별 로딩 표시용) */
        void onLineStart(String lineId);

        /** 토큰 단위 부분 출력. 사용 안 할 거면 호출하지 않아도 된다. */
        void onLineDelta(String lineId, String chunk);

        /** 이 줄 확정 */
        void onLineDone(LineResult result);

        /** 이 줄만 실패. retryable=true면 프론트에 재시도 버튼이 뜬다. */
        void onLineError(String lineId, String code, String message, boolean retryable);
    }
}
