package com.lyricfit.api.engine;

import com.lyricfit.api.dto.Dtos.Analysis;
import com.lyricfit.api.dto.Dtos.ParseResponse;

/**
 * ★ BE1(메인 엔진) 담당 인터페이스 ★
 *
 * BE3는 이 인터페이스만 호출한다. 구현 내부(CMUdict 로딩 방식, 파싱 알고리즘)는
 * 전적으로 BE1의 영역이며 API 레이어는 관여하지 않는다.
 *
 * 구현 시 지켜야 할 계약:
 *  - analyze()는 절대 예외를 던지지 않는다. 계산 불가 시 uncertain=true 로 표시한다.
 *    (기능정의서 5장: `?`는 표시일 뿐 생성을 막지 않는다)
 *  - CMUdict 등 사전은 반드시 빈(bean) 생성 시 1회만 메모리에 올린다.
 *    요청마다 파일을 읽으면 실시간 카운터가 죽는다.
 *  - analyze()는 실시간 카운터 경로라 호출 빈도가 가장 높다. 목표 1ms 이하.
 */
public interface LyricEngine {

    /** F-01 + F-02: 원문 → 섹션/줄 분리 + 줄별 목표 음절 수 */
    ParseResponse parse(String rawText);

    /** F-05~F-07: 한 줄(한국어/영어/혼합) → 음절 수, 불확실 여부, 강세 토큰 */
    Analysis analyze(String id, String text);
}
