package com.ssafy.hotelpms.common.privacy;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class PersonalInfoMaskerTest {

    @ParameterizedTest
    @CsvSource({
            "010-1234-5678, 010-****-5678",
            "01012345678, 010-****-5678",
            "+821012345678, 010-****-5678",
            "+82 10-9876-5432, 010-****-5432",
            "010 9876 5432, 010-****-5432",
            "1234567, *******"
    })
    void masksPhone(String phone, String expected) {
        assertThat(PersonalInfoMasker.maskPhone(phone)).isEqualTo(expected);
    }

    @ParameterizedTest
    @CsvSource({
            "hong@example.com, ho***@example.com",
            "h@example.com, h***@example.com",
            "not-an-email, ***"
    })
    void masksEmail(String email, String expected) {
        assertThat(PersonalInfoMasker.maskEmail(email)).isEqualTo(expected);
    }

    @Test
    void keepsEmptyValues() {
        assertThat(PersonalInfoMasker.maskPhone(null)).isNull();
        assertThat(PersonalInfoMasker.maskPhone("")).isEmpty();
        assertThat(PersonalInfoMasker.maskEmail(null)).isNull();
        assertThat(PersonalInfoMasker.maskEmail(" ")).isEqualTo(" ");
    }
}
