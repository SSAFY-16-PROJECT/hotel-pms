package com.ssafy.hotelpms.contract.guest;

import java.util.Collection;
import java.util.List;
import java.util.Map;

public interface GuestContract {

    long findOrCreate(GuestInput input);

    List<Long> searchGuestIds(String q);

    Map<Long, GuestBrief> findGuestBriefs(Collection<Long> guestIds);

    record GuestInput(String nameKo, String nameEn, String phone, String nationality, String email) {
    }

    record GuestBrief(long id, String nameKo, String nameEn, String nationality,
                      String maskedPhone, String maskedEmail) {
    }
}
