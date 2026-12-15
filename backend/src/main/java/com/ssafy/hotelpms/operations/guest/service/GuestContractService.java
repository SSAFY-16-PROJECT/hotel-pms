package com.ssafy.hotelpms.operations.guest.service;

import com.ssafy.hotelpms.common.privacy.PersonalInfoMasker;
import com.ssafy.hotelpms.contract.guest.GuestContract;
import com.ssafy.hotelpms.operations.guest.domain.Guest;
import com.ssafy.hotelpms.operations.guest.domain.GuestNames;
import com.ssafy.hotelpms.operations.guest.domain.GuestSearch;
import com.ssafy.hotelpms.operations.guest.domain.PhoneNumbers;
import com.ssafy.hotelpms.operations.guest.repository.GuestRepository;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class GuestContractService implements GuestContract {

    private static final int SEARCH_LIMIT = 100;
    private static final int PHONE_MAX_LENGTH = 30;
    private static final int NAME_KO_MAX_LENGTH = 50;
    private static final int NAME_EN_MAX_LENGTH = 100;
    private static final int EMAIL_MAX_LENGTH = 100;

    private final GuestRepository guestRepository;

    // 예약 저장 트랜잭션 안에서 불린다(D-20, D-30)
    @Override
    @Transactional
    public long findOrCreate(GuestInput input) {
        String phone = PhoneNumbers.normalize(input.phone());
        if (phone == null || phone.length() > PHONE_MAX_LENGTH) {
            throw GuestInputErrors.invalidField("phone", "전화번호를 확인하십시오");
        }
        String nameKo = GuestNames.normalizeKo(input.nameKo());
        String nameEn = GuestNames.normalizeEn(input.nameEn());
        if (nameKo == null && nameEn == null) {
            throw GuestInputErrors.invalidField("name", "한글 이름과 영문 이름 중 하나 이상 입력하십시오");
        }
        String nationality = normalizeNationality(input.nationality());
        String email = blankToNull(input.email());
        checkLength("nameKo", nameKo, NAME_KO_MAX_LENGTH);
        checkLength("nameEn", nameEn, NAME_EN_MAX_LENGTH);
        checkLength("email", email, EMAIL_MAX_LENGTH);

        List<Long> inserted = guestRepository.insertIfAbsent(nameKo, nameEn, nationality, email, phone);
        if (!inserted.isEmpty()) {
            return inserted.getFirst();
        }
        Guest guest = guestRepository.findByPhoneForUpdate(phone).orElseThrow();
        guest.fillBlanks(nameKo, nameEn, nationality, email);
        return guest.getId();
    }

    @Override
    @Transactional(readOnly = true)
    public List<Long> searchGuestIds(String q) {
        if (q == null || q.isBlank()) {
            return List.of();
        }
        GuestSearch search = GuestSearch.of(q);
        return guestRepository.search(search.textPattern(), search.phonePattern(), PageRequest.of(0, SEARCH_LIMIT))
                .map(Guest::getId)
                .getContent();
    }

    @Override
    @Transactional(readOnly = true)
    public Map<Long, GuestBrief> findGuestBriefs(Collection<Long> guestIds) {
        return guestRepository.findAllById(guestIds).stream()
                .map(guest -> new GuestBrief(guest.getId(), guest.getNameKo(), guest.getNameEn(),
                        guest.getNationality(), PersonalInfoMasker.maskPhone(guest.getPhone()),
                        PersonalInfoMasker.maskEmail(guest.getEmail())))
                .collect(Collectors.toMap(GuestBrief::id, Function.identity()));
    }

    // 잘못된 국적은 버린다. 예약 저장을 막을 값이 아니다
    private static String normalizeNationality(String nationality) {
        String value = blankToNull(nationality);
        if (value == null) {
            return null;
        }
        value = value.toUpperCase(Locale.ROOT);
        return value.matches("[A-Z]{2}") ? value : null;
    }

    private static void checkLength(String field, String value, int max) {
        if (value != null && value.length() > max) {
            throw GuestInputErrors.invalidField(field, max + "자 이내로 입력하십시오");
        }
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.strip();
    }
}
