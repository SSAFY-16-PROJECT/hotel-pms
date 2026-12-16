package com.ssafy.hotelpms.operations;

import com.ssafy.hotelpms.contract.reservation.ReservationEventContract;
import org.springframework.stereotype.Component;

@Component
public class OperationsContractStub implements ReservationEventContract {

    @Override
    public void handle(ReservationEvent event) {
    }
}
