package com.lyricfit.api.config;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.servers.Server;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.List;

@Configuration
public class OpenApiConfig {

    @Bean
    public OpenAPI lyricFitOpenApi() {
        Info info = new Info()
                .title("LyricFit API")
                .version("0.1.0")
                .description("""
                        한국어 가사 → 영어 커버용 번안 도구의 백엔드 API.

                        **서버는 무상태다.** 로그인·영구 저장이 MVP 제외 범위라 세션도 DB도 없다.
                        되돌리기(F-08)와 전체 복사(F-09)는 프론트 로컬 상태로 처리한다.

                        ---

                        ### 프론트가 알아야 할 것

                        - `/v1/syllables` 는 **배치**다. 키 입력마다 부르지 말고 200ms 디바운스 후
                          변경된 줄만 묶어서 보낼 것. 한 번에 최대 60줄.
                        - `tokens[].offset` 은 원문 문자열 안의 시작 인덱스다. 그 위치만 굵게 칠하면 F-07 끝.
                          `stressIndex` 는 토큰 내 주강세 음절 순번, 없으면 `-1`.
                        - `/v1/translate/section` 은 **SSE** 다. Swagger UI 의 Try it out 으로는
                          제대로 안 보이니 `curl -N` 이나 브라우저 `EventSource` 로 확인할 것.
                        - **음절 불일치는 오류가 아니다.** `match: false` 로 정상 전달되며 자동 재생성하지 않는다.
                        - 모든 오류는 `{ "error": { code, message, retryable } }` 한 가지 모양이다.
                        """);

        return new OpenAPI()
                .info(info)
                .servers(List.of(
                        new Server().url("http://localhost:8080").description("로컬"),
                        new Server().url("/").description("현재 서버")
                ));
    }
}
