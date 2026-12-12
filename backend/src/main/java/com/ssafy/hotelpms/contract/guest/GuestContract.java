package com.ssafy.hotelpms.contract.guest;

public interface GuestContract {

    long findOrCreate(GuestInput input);

    record GuestInput(String name, String phone, String nationality, String email) {
    }
}
