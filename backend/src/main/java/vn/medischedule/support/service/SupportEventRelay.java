package vn.medischedule.support.service;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/** Nghe sự kiện CSKH sau khi transaction commit rồi đẩy qua {@link SupportEventPublisher}. */
@Component
@RequiredArgsConstructor
public class SupportEventRelay {

    private final SupportEventPublisher publisher;

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void on(SupportEvents.MessageCreated e) {
        if (e.customerKey() != null && e.forCustomer() != null) {
            publisher.toCustomer(e.customerKey(), SupportEvents.MESSAGE, e.forCustomer());
        }
        publisher.toStaff(SupportEvents.MESSAGE, e.forStaff());
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void on(SupportEvents.ConversationUpdated e) {
        publisher.toStaff(SupportEvents.CONVERSATION, e.event());
    }
}
