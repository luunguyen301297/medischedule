# TECH REVIEW REPORT: Tab "Hồ sơ bệnh án"

- **Verdict:** APPROVED
- **Reviewer:** Tech Lead
- **Revision Round:** 1

Đối chiếu đủ AC-01…AC-24 với design. AC-02 và AC-11 không cần làm gì thêm vì layout guard và trang hồ sơ lượt khám đã xử lý.
Không đổi schema, API gọn, không cần phase `contract`.

## Action Items (dev phải theo)

1. **Một transaction cho AC-08b:** `updateMine` nằm trong `PatientService` (lớp đã có `@Transactional`). `AuthService.updateContact`
   không được tự mở `REQUIRES_NEW`. Test: SĐT trùng tài khoản khác thì hồ sơ không đổi.
2. **Không nhận `bhytRate` hoặc id hồ sơ từ client.** `SelfPatientRequest` không có các trường này; có trường lạ thì Jackson bỏ qua,
   không lỗi. Test: đổi số thẻ thì `bhytRate` thành null, giữ số thẻ thì `bhytRate` giữ nguyên.
3. **Mã lỗi để web gán vào field:** dùng `PHONE_EXISTS` và `NATIONAL_ID_EXISTS`; message theo đúng câu trong AC-08 / AC-08b.
4. **Module boundary:** `emr` không query bảng `prescription*`, mà gọi `PrescriptionService.itemsForPatient(...)`, method mới
   bên `pharmacy`. Không thêm join chéo mới ở repository của module khác.
5. **TrendChart** chỉ lấy màu từ `var(--ms-*)`, không box-shadow, không mã màu cứng. Mỗi biểu đồ có bảng số liệu đi kèm (AC-22).
6. **Migration V32:** idempotent theo `booking_code`. Hash bcrypt `12345678` phải verify được bằng `BCryptPasswordEncoder` thì
   mới dán vào migration. Comment đầu file ghi rõ GĐ-09: tài khoản test dùng mật khẩu ai cũng biết, phải xóa trước khi lên
   production. Chỉ chạy trên DB dev/QA đã kiểm `DB_URL`.
7. **Test:** unit cho `updateMine` (trùng CCCD, trùng SĐT, quy tắc mức hưởng BHYT), integration cho `summary` (lượt chưa
   ký bị loại, có lượt không xét nghiệm), test chạy trên DB `qa_*`.
