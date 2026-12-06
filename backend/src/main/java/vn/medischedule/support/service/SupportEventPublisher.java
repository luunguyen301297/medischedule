package vn.medischedule.support.service;

/**
 * Đẩy sự kiện tới client đang nghe. Bản hiện tại ({@link SupportEventHub}) giữ kết nối SSE trong bộ nhớ một instance
 * (D4); chạy nhiều instance thì thay bằng bản Redis pub/sub mà không đổi service.
 */
public interface SupportEventPublisher {

    /** Gửi tới mọi kết nối của một khách (khoá {@link CustomerIdentity#channelKey()}). */
    void toCustomer(String customerKey, String eventName, Object data);

    /** Gửi tới mọi kết nối nhân viên (kênh chung). */
    void toStaff(String eventName, Object data);
}
