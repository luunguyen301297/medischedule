# TEST REPORT: Module Dược sĩ (DS0–DS3)

- **Backend compile:** PASS bằng JDK 21.
- **Frontend build:** PASS `npm --prefix web run build`.
- **Migration:** PASS V23, bảng `drug_stock_adjustment` và `purchase_request` tồn tại.
- **Seed:** PASS 4 thuốc và 4 lô demo.
- **Unit test:** PASS 3 test Dược sĩ, 0 failures, 0 errors.
- **Browser:** PASS đăng nhập role PHARMACIST và điều hướng `/admin/pharmacy`; tab Tồn kho hiển thị 4 thuốc.

## Test tự động

| Kịch bản | Kết quả |
|---|---|
| Cấp phát bị chặn khi tồn kho không đủ | PASS |
| Bán lẻ tạo hóa đơn UNPAID | PASS |
| Lô hết hạn không tính tồn khả dụng | PASS |
| API role Dược sĩ truy cập được | PASS |
| Role Lễ tân bị 403 khi gọi API Dược sĩ | PASS |

## Kiểm browser thủ công

| Màn | Kết quả |
|---|---|
| Đăng nhập `duocsi/demo@123` | PASS, chuyển `/admin/pharmacy` |
| Menu Dược sĩ | PASS, chỉ hiện Dược sĩ cho role PHARMACIST |
| Tab Tồn kho | PASS, hiển thị 4 thuốc seed |
| Tab Đơn chờ cấp | PASS, Empty state khi chưa có đơn SIGNED |

## Hạn chế chưa kiểm

- Đơn thuốc thật `SIGNED/DISPENSED` cần dữ liệu bác sĩ kê đơn.
- Hai dược sĩ cấp đồng thời cần integration test DB qa_*.
- Bán lẻ với giao dịch trừ kho + invoice cần integration test DB qa_*.
