package com.ssafy.hotelpms.operations.guest;

import static org.assertj.core.api.Assertions.assertThat;

import com.ssafy.hotelpms.operations.guest.domain.PhoneNumbers;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class PhoneNumbersTest {

    @ParameterizedTest
    @CsvSource({
            "010-1234-5678, +821012345678",
            "01012345678, +821012345678",
            "' 010 1234 5678 ', +821012345678",
            "(02) 123-4567, +8221234567",
            "+82 10-1234-5678, +821012345678",
            "+821012345678, +821012345678",
            "+63 917 123 4410, +639171234410",
            "639171234410, +639171234410"
    })
    void normalizesPhone(String raw, String expected) {
        assertThat(PhoneNumbers.normalize(raw)).isEqualTo(expected);
    }

    @Test
    void returnsNullWithoutDigits() {
        assertThat(PhoneNumbers.normalize(null)).isNull();
        assertThat(PhoneNumbers.normalize("")).isNull();
        assertThat(PhoneNumbers.normalize("없음 - ")).isNull();
    }

    @ParameterizedTest
    @ValueSource(strings = {"010-****-1329", "+63-***-****-4410", "1", "010-1329", "+82101329"})
    void returnsNullForMaskedOrShortPhone(String raw) {
        assertThat(PhoneNumbers.normalize(raw)).isNull();
    }
}
