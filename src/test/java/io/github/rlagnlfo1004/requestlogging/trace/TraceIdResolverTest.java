package io.github.rlagnlfo1004.requestlogging.trace;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class TraceIdResolverTest {

    private final TraceIdResolver resolver = new TraceIdResolver(8);

    @Test
    void 형식에_맞는_값은_그대로_쓴다() {
        assertThat(resolver.resolve("gw-9f2c1a7e")).isEqualTo("gw-9f2c1a7e");
    }

    @Test
    void 값이_없으면_8자리_새_값을_만든다() {
        assertThat(resolver.resolve(null)).hasSize(8).matches("[0-9a-f]{8}");
    }

    @Test
    void 줄바꿈이나_긴_값은_버리고_새로_만든다() {
        assertThat(resolver.resolve("abc\nINFO 가짜 로그")).hasSize(8).doesNotContain("\n");
        assertThat(resolver.resolve("a".repeat(65))).hasSize(8);
    }
}
