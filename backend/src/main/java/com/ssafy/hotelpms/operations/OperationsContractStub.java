package com.ssafy.hotelpms.operations;

import com.ssafy.hotelpms.contract.folio.FolioContract;
import com.ssafy.hotelpms.contract.guest.GuestContract;
import com.ssafy.hotelpms.contract.reservation.ReservationEventContract;
import org.springframework.stereotype.Component;

@Component
public class OperationsContractStub implements
        ReservationEventContract,
        FolioContract,
        GuestContract {

    @Override
    public void handle(ReservationEvent event) {
    }

    @Override
    public long openFolio(OpenFolioCommand command) {
        return 1L;
    }

    @Override
    public void recordPrepaid(PaymentCommand command) {
    }

    @Override
    public void recordRefund(PaymentCommand command) {
    }

    @Override
    public void settleAndClose(SettleCommand command) {
    }

    @Override
    public long findOrCreate(GuestInput input) {
        return 1L;
    }
}
