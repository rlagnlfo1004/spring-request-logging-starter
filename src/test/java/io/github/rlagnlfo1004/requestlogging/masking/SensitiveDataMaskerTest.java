package io.github.rlagnlfo1004.requestlogging.masking;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;

class SensitiveDataMaskerTest {

    private final SensitiveDataMasker masker = new SensitiveDataMasker(List.of("nickname"));

    @Test
    void JSON_의_민감한_키는_값_전체를_가린다() {
        String json = "{\"email\":\"a@b.com\",\"password\":\"p@ss \\\"word\",\"refreshToken\":\"eyJ\",\"age\":3}";
        assertThat(masker.mask(json))
                .isEqualTo("{\"email\":\"a@b.com\",\"password\":\"****\",\"refreshToken\":\"****\",\"age\":3}");
    }

    @Test
    void 키_일부만_맞아도_가린다() {
        assertThat(masker.mask("{\"newPassword\":\"x\",\"user_secret\":1}"))
                .isEqualTo("{\"newPassword\":\"****\",\"user_secret\":****}");
    }

    @Test
    void 잘린_JSON_도_앞부분까지_가린다() {
        assertThat(masker.mask("{\"name\":\"kim\",\"password\":\"abcd")).isEqualTo("{\"name\":\"kim\",\"password\":\"****\"");
    }

    @Test
    void 폼과_쿼리_문자열을_가린다() {
        assertThat(masker.mask("id=kim&password=1234&token=t")).isEqualTo("id=kim&password=****&token=****");
    }

    @Test
    void 추가한_키도_가린다() {
        assertThat(masker.mask("{\"nickname\":\"하마\"}")).isEqualTo("{\"nickname\":\"****\"}");
    }

    @Test
    void 값_형식이_개인정보면_키와_상관없이_일부를_가린다() {
        assertThat(masker.mask("memo=900101-1234567")).isEqualTo("memo=900101-1******");
        assertThat(masker.mask("{\"phone\":\"010-1234-5678\"}")).isEqualTo("{\"phone\":\"010-****-5678\"}");
        assertThat(masker.mask("card 1234-5678-9012-3456")).isEqualTo("card 1234-****-****-3456");
    }

    @Test
    void 헤더는_이름이_민감하면_값_전체를_가린다() {
        assertThat(masker.maskHeader("Authorization", "Bearer abc")).isEqualTo("****");
        assertThat(masker.maskHeader("Accept", "application/json")).isEqualTo("application/json");
    }
}
