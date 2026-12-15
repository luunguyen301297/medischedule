
---

### C-nho — Tách màn tài khoản nhân viên / bệnh nhân (`split-admin-accounts`)

**Phase**: `idle` ✅ ĐÓNG (2026-11-25).

**Thời gian**:

| Phase | Tổng | Chờ user | Làm việc |
|---|---|---|---|
| dev | 17p | 0p | 17p |
| **Cộng** | 17p | 0p | 17p |

## Artifacts Registry (⬜ chưa có · ✅ đã có — tác giả artifact đổi khi ghi xong, điền đường dẫn)

| Artifact | Trạng thái | Đường dẫn |
|---|---|---|
| BA Spec | ⬜ | docs/tasks/split-admin-accounts-ba-spec.md |
| Tech Design | ⬜ | docs/design/split-admin-accounts-tech-design.md (Full / G nhiều hướng fix) |
| TL Review | ⬜ | docs/reviews/design-review-split-admin-accounts.md (chỉ khi có action item; không thì ghi "inline") |
| API Spec | ⬜ | docs/api/split-admin-accounts-api-spec.md (khi needs_api_detail) |
| DB Migration | ⬜ | backend/src/main/resources/db/migration/… (khi needs_db_detail) |
| UX Spec | ⬜ | docs/design/split-admin-accounts-ux-spec.md (không bắt buộc) |
| Test cases | ⬜ | docs/tests/split-admin-accounts-test-cases.md |

## Báo cáo (phiên con append cuối mỗi mốc: phase, việc xong, commit, test)

## Câu hỏi mở / Lệch spec (phiên con ghi vào đây VÀ báo điều phối — chưa giải quyết thì không đi tiếp)

---

### B — Migration CSDL theo thiết kế đã duyệt (29 bảng) (`db-core-schema`)

**Phase**: `idle` ✅ ĐÓNG (2026-11-26).

**Thời gian**:

| Phase | Tổng | Chờ user | Làm việc |
|---|---|---|---|
| dev | 1g00 | 0p | 1g00 |
| **Cộng** | 1g00 | 0p | 1g00 |

## Artifacts Registry (⬜ chưa có · ✅ đã có — tác giả artifact đổi khi ghi xong, điền đường dẫn)

| Artifact | Trạng thái | Đường dẫn |
|---|---|---|
| BA Spec | ⬜ | docs/tasks/db-core-schema-ba-spec.md |
| Tech Design | ⬜ | docs/design/db-core-schema-tech-design.md (Full / G nhiều hướng fix) |
| TL Review | ⬜ | docs/reviews/design-review-db-core-schema.md (chỉ khi có action item; không thì ghi "inline") |
| API Spec | ⬜ | docs/api/db-core-schema-api-spec.md (khi needs_api_detail) |
| DB Migration | ✅ | backend/src/main/resources/db/migration/V5__users_google_login_and_reset.sql, V6__clinic_core_schema.sql |
| UX Spec | ⬜ | docs/design/db-core-schema-ux-spec.md (không bắt buộc) |
| Test cases | ⬜ | docs/tests/db-core-schema-test-cases.md |

## Báo cáo (phiên con append cuối mỗi mốc: phase, việc xong, commit, test)

## Câu hỏi mở / Lệch spec (phiên con ghi vào đây VÀ báo điều phối — chưa giải quyết thì không đi tiếp)

- dev: viết V5 (users: password_hash nullable, google_sub, reset_*, fcm_token, CHECK) + V6 (26 bảng theo thiết kế bản 2); User.passwordHash bỏ nullable=false. `mvnw compile` OK. CHƯA chạy migration trên Postgres (Docker tắt). Chưa commit.
- test: Flyway áp V1–V6 + seed lên qa_db_core_schema OK, app khởi động (ddl validate OK). 29 bảng; smoke SQL: CHECK login users, unique slot, walk-in qua, FK ghép shift/doctor, CHECK ai_analysis đều đúng. Đã drop DB qa.

---

### B — Entity JPA cho 26 bảng V6 + bổ sung User (`jpa-entities`)

**Phase**: `idle` ✅ ĐÓNG (2026-11-26).

**Thời gian**:

| Phase | Tổng | Chờ user | Làm việc |
|---|---|---|---|
| dev | 2p | 0p | 2p |
| code-review | 1p | 0p | 1p |
| **Cộng** | 4p | 0p | 4p |

## Artifacts Registry (⬜ chưa có · ✅ đã có — tác giả artifact đổi khi ghi xong, điền đường dẫn)

| Artifact | Trạng thái | Đường dẫn |
|---|---|---|
| BA Spec | ⬜ | docs/tasks/jpa-entities-ba-spec.md |
| Tech Design | ⬜ | docs/design/jpa-entities-tech-design.md (Full / G nhiều hướng fix) |
| TL Review | ⬜ | docs/reviews/design-review-jpa-entities.md (chỉ khi có action item; không thì ghi "inline") |
| API Spec | ⬜ | docs/api/jpa-entities-api-spec.md (khi needs_api_detail) |
| DB Migration | ⬜ | backend/src/main/resources/db/migration/… (khi needs_db_detail) |
| UX Spec | ⬜ | docs/design/jpa-entities-ux-spec.md (không bắt buộc) |
| Test cases | ⬜ | docs/tests/jpa-entities-test-cases.md |

## Báo cáo (phiên con append cuối mỗi mốc: phase, việc xong, commit, test)

## Câu hỏi mở / Lệch spec (phiên con ghi vào đây VÀ báo điều phối — chưa giải quyết thì không đi tiếp)

- dev: 26 entity mới (clinic, patient, schedule, booking, emr, pharmacy, billing, aftercare, commission, notification, system, ai) + User thêm googleSub/resetTokenHash/resetExpiresAt/fcmToken. Cùng module @ManyToOne LAZY, khác module id Long. compile OK; app khởi động trên qa_jpa_entities (ddl validate OK); so cột DB↔entity 29/29 bảng khớp đủ. Đã drop DB qa. Chưa commit.

---

### B — Javadoc cho mọi bảng và cột trong entity (`entity-docs`)

**Phase**: `idle` ✅ ĐÓNG (2026-11-26).

**Thời gian**:

| Phase | Tổng | Chờ user | Làm việc |
|---|---|---|---|
| dev | 2p | 0p | 2p |
| **Cộng** | 2p | 0p | 2p |

## Artifacts Registry (⬜ chưa có · ✅ đã có — tác giả artifact đổi khi ghi xong, điền đường dẫn)

| Artifact | Trạng thái | Đường dẫn |
|---|---|---|
| BA Spec | ⬜ | docs/tasks/entity-docs-ba-spec.md |
| Tech Design | ⬜ | docs/design/entity-docs-tech-design.md (Full / G nhiều hướng fix) |
| TL Review | ⬜ | docs/reviews/design-review-entity-docs.md (chỉ khi có action item; không thì ghi "inline") |
| API Spec | ⬜ | docs/api/entity-docs-api-spec.md (khi needs_api_detail) |
| DB Migration | ⬜ | backend/src/main/resources/db/migration/… (khi needs_db_detail) |
| UX Spec | ⬜ | docs/design/entity-docs-ux-spec.md (không bắt buộc) |
| Test cases | ⬜ | docs/tests/entity-docs-test-cases.md |

## Báo cáo (phiên con append cuối mỗi mốc: phase, việc xong, commit, test)

## Câu hỏi mở / Lệch spec (phiên con ghi vào đây VÀ báo điều phối — chưa giải quyết thì không đi tiếp)

- dev: Javadoc 1 dòng cho mọi field của 29 entity (245 dòng), không đổi code. compile OK. Chưa commit.

---

### B — Menu admin 2 cấp: Cài đặt > Trang chủ (`admin-menu-settings`)

**Phase**: `idle` ✅ ĐÓNG (2026-11-27).

**Thời gian**:

| Phase | Tổng | Chờ user | Làm việc |
|---|---|---|---|
| dev | 23p | 0p | 23p |
| **Cộng** | 23p | 0p | 23p |

## Artifacts Registry (⬜ chưa có · ✅ đã có — tác giả artifact đổi khi ghi xong, điền đường dẫn)

| Artifact | Trạng thái | Đường dẫn |
|---|---|---|
| BA Spec | ⬜ | docs/tasks/admin-menu-settings-ba-spec.md |
| Tech Design | ⬜ | docs/design/admin-menu-settings-tech-design.md (Full / G nhiều hướng fix) |
| TL Review | ⬜ | docs/reviews/design-review-admin-menu-settings.md (chỉ khi có action item; không thì ghi "inline") |
| API Spec | ⬜ | docs/api/admin-menu-settings-api-spec.md (khi needs_api_detail) |
| DB Migration | ⬜ | backend/src/main/resources/db/migration/… (khi needs_db_detail) |
| UX Spec | ⬜ | docs/design/admin-menu-settings-ux-spec.md (không bắt buộc) |
| Test cases | ⬜ | docs/tests/admin-menu-settings-test-cases.md |

## Báo cáo (phiên con append cuối mỗi mốc: phase, việc xong, commit, test)

## Câu hỏi mở / Lệch spec (phiên con ghi vào đây VÀ báo điều phối — chưa giải quyết thì không đi tiếp)

---

### C-nho — Đăng nhập bằng số điện thoại (`login-phone`)

**Phase**: `idle` ✅ ĐÓNG (2026-11-27).

**Thời gian**:

| Phase | Tổng | Chờ user | Làm việc |
|---|---|---|---|
| dev | 12p | 0p | 12p |
| **Cộng** | 12p | 0p | 12p |

## Artifacts Registry (⬜ chưa có · ✅ đã có — tác giả artifact đổi khi ghi xong, điền đường dẫn)

| Artifact | Trạng thái | Đường dẫn |
|---|---|---|
| BA Spec | ⬜ | docs/tasks/login-phone-ba-spec.md |
| Tech Design | ⬜ | docs/design/login-phone-tech-design.md (Full / G nhiều hướng fix) |
| TL Review | ⬜ | docs/reviews/design-review-login-phone.md (chỉ khi có action item; không thì ghi "inline") |
| API Spec | ⬜ | docs/api/login-phone-api-spec.md (khi needs_api_detail) |
| DB Migration | ⬜ | backend/src/main/resources/db/migration/… (khi needs_db_detail) |
| UX Spec | ⬜ | docs/design/login-phone-ux-spec.md (không bắt buộc) |
| Test cases | ⬜ | docs/tests/login-phone-test-cases.md |

## Báo cáo (phiên con append cuối mỗi mốc: phase, việc xong, commit, test)

## Câu hỏi mở / Lệch spec (phiên con ghi vào đây VÀ báo điều phối — chưa giải quyết thì không đi tiếp)

---

### Full — Admin: menu Chuyên khoa quản lý chuyên khoa và phòng khám (`clinic-specialty-admin`)

**Phase**: `idle` ✅ ĐÓNG (2026-11-27).

Menu Cài đặt > Chuyên khoa: CRUD chuyên khoa + phòng khám (admin), GET /api/public/specialties cho form đặt lịch trang chủ, V8 index lower(name) + seed 10 chuyên khoa, seed dev phòng P101–P110. QA: 37/37 JUnit, chạy thật đạt.

**Thời gian**:

| Phase | Tổng | Chờ user | Làm việc |
|---|---|---|---|
| ba | 3p | 0p | 3p |
| design | 1p | 0p | 1p |
| tl-review | 0p | 0p | 0p |
| dev | 4p | 0p | 4p |
| code-review | 1p | 0p | 1p |
| qa-run | 14p | 0p | 14p |
| **Cộng** | 24p | 0p | 24p |

## Artifacts Registry (⬜ chưa có · ✅ đã có — tác giả artifact đổi khi ghi xong, điền đường dẫn)

| Artifact | Trạng thái | Đường dẫn |
|---|---|---|
| BA Spec | ✅ | docs/tasks/clinic-specialty-admin-ba-spec.md |
| Tech Design | ✅ | docs/design/clinic-specialty-admin-tech-design.md (Full / G nhiều hướng fix) |
| TL Review | ✅ | docs/reviews/design-review-clinic-specialty-admin.md (chỉ khi có action item; không thì ghi "inline") |
| API Spec | ⬜ | docs/api/clinic-specialty-admin-api-spec.md (khi needs_api_detail) |
| DB Migration | ⬜ | backend/src/main/resources/db/migration/… (khi needs_db_detail) |
| UX Spec | ⬜ | docs/design/clinic-specialty-admin-ux-spec.md (không bắt buộc) |
| Test cases | ⬜ | docs/tests/clinic-specialty-admin-test-cases.md |

## Báo cáo (phiên con append cuối mỗi mốc: phase, việc xong, commit, test)
- code-review SỬA DONE: commit 767a415 (lỗi tải chuyên khoa hiện thông báo riêng, vẫn khóa gửi); `npm run typecheck` sạch; chưa kiểm trên trình duyệt.
- dev DONE: commit e414aa7; ClinicCatalogServiceTest 15/15 PASS; `npm run typecheck` sạch. Chưa kiểm trên trình duyệt, V8 chưa chạy trên DB nào. `.claude/PROJECT/architecture.md` ngoài phạm vi nên không sửa.

## Câu hỏi mở / Lệch spec (phiên con ghi vào đây VÀ báo điều phối — chưa giải quyết thì không đi tiếp)

- ba: spec duyệt; user chọn xóa-nếu-chưa-dùng, chặn ngừng CK còn phòng, bỏ phòng dùng chung, nối trang chủ luôn.
- design/tl-review: APPROVED, action items ở docs/reviews/design-review-clinic-specialty-admin.md. Nhánh feat/clinic-specialty-admin.

---

### C — Chọn bác sĩ cho chuyên khoa, hiện tên khi chỉ có 1 bác sĩ (`specialty-doctor`)

**Phase**: `idle` ✅ ĐÓNG (2026-11-27).

**Thời gian**:

| Phase | Tổng | Chờ user | Làm việc |
|---|---|---|---|
| ba | 1p | 0p | 1p |
| tl-review | 0p | 0p | 0p |
| dev | 4p | 0p | 4p |
| code-review | 0p | 0p | 0p |
| qa-run | 11p | 0p | 11p |
| **Cộng** | 18p | 0p | 18p |

## Artifacts Registry (⬜ chưa có · ✅ đã có — tác giả artifact đổi khi ghi xong, điền đường dẫn)

| Artifact | Trạng thái | Đường dẫn |
|---|---|---|
| BA Spec | ✅ | docs/tasks/specialty-doctor-ba-spec.md |
| Tech Design | ⬜ | docs/design/specialty-doctor-tech-design.md (Full / G nhiều hướng fix) |
| TL Review | ✅ | docs/reviews/design-review-specialty-doctor.md |
| API Spec | ⬜ | docs/api/specialty-doctor-api-spec.md (khi needs_api_detail) |
| DB Migration | ✅ | backend/src/main/resources/db/migration/V9__assign_and_mock_specialty_doctors.sql (dữ liệu mẫu) |
| UX Spec | ⬜ | docs/design/specialty-doctor-ux-spec.md (không bắt buộc) |
| Test cases | ✅ | docs/tests/specialty-doctor-test-cases.md |

## Báo cáo (phiên con append cuối mỗi mốc: phase, việc xong, commit, test)

- 2026-11-27 · ba/tl-review: spec duyệt (17 AC, GĐ-01…05); TL APPROVED, không migration, action items ở design-review.
- 2026-11-27 · dev: BE (`AuthService.activeDoctors`, `StaffRepository`, `GET /api/admin/doctors`, `doctorUserIds` /
  `singleRoomName` / `singleDoctorName`) + FE (ô Bác sĩ, dòng phụ). Typecheck sạch. Chưa commit.
- 2026-11-27 · code-review: LGTM (0 Critical/Major), đã áp nit `doctorOptions`.
- 2026-11-27 · qa-run: tự động xanh trên `qa_specialty_doctor` (IT 32, UT 18, AuthServiceTest 4); DB tạm đã drop.
  **Còn lại: user tự kiểm giao diện thủ công** theo mục "Kiểm thủ công (UI)" trong
  `docs/tests/specialty-doctor-test-cases.md` (AC-01, AC-13, dòng phụ AC-09/10/11/16/17) — cần restart backend :8085.

## Câu hỏi mở / Lệch spec (phiên con ghi vào đây VÀ báo điều phối — chưa giải quyết thì không đi tiếp)

- 2026-11-27 · dev (thêm theo yêu cầu user): V9 dữ liệu mẫu — gán bác sĩ chưa có khoa vào khoa trống, tạo bác sĩ mẫu
  (`bs.mau<id>@medischedule.test`, mật khẩu ngẫu nhiên không đăng nhập được) cho khoa còn trống. Thử trên bản chép DB
  dev: 10/10 khoa có bác sĩ (3 thật + 7 mẫu), chạy lại không đổi; IT/UT xanh qua Flyway. DB dev 5435 nhận V9 khi
  restart backend.

- [ ] Kiểm UI thủ công (user làm): đạt → commit + đóng task; lỗi → ghi lại đây, quay về `dev`.

---

### Full — Ca làm việc + Lịch làm việc nhân viên (`work-shift`)

**Phase**: `idle` ✅ ĐÓNG (2026-11-27).

**Thời gian**:

| Phase | Tổng | Chờ user | Làm việc |
|---|---|---|---|
| ba | 2p | 0p | 2p |
| design | 1p | 0p | 1p |
| tl-review | 0p | 0p | 0p |
| dev | 7p | 0p | 7p |
| code-review | 0p | 0p | 0p |
| qa-plan | 1g23 | 0p | 1g23 |
| **Cộng** | 1g35 | 0p | 1g35 |

## Artifacts Registry (⬜ chưa có · ✅ đã có — tác giả artifact đổi khi ghi xong, điền đường dẫn)

| Artifact | Trạng thái | Đường dẫn |
|---|---|---|
| BA Spec | ⬜ | docs/tasks/work-shift-ba-spec.md |
| Tech Design | ⬜ | docs/design/work-shift-tech-design.md (Full / G nhiều hướng fix) |
| TL Review | ⬜ | docs/reviews/design-review-work-shift.md (chỉ khi có action item; không thì ghi "inline") |
| API Spec | ⬜ | docs/api/work-shift-api-spec.md (khi needs_api_detail) |
| DB Migration | ⬜ | backend/src/main/resources/db/migration/… (khi needs_db_detail) |
| UX Spec | ⬜ | docs/design/work-shift-ux-spec.md (không bắt buộc) |
| Test cases | ⬜ | docs/tests/work-shift-test-cases.md |

## Báo cáo (phiên con append cuối mỗi mốc: phase, việc xong, commit, test)

## Câu hỏi mở / Lệch spec (phiên con ghi vào đây VÀ báo điều phối — chưa giải quyết thì không đi tiếp)

---

### B — Danh sách bác sĩ theo chuyên khoa ở trang Chuyên khoa (`specialty-doctor-list`)

**Phase**: `idle` ✅ ĐÓNG (2026-11-27).

**Thời gian**:

| Phase | Tổng | Chờ user | Làm việc |
|---|---|---|---|
| dev | 2p | 0p | 2p |
| **Cộng** | 2p | 0p | 2p |

## Artifacts Registry (⬜ chưa có · ✅ đã có — tác giả artifact đổi khi ghi xong, điền đường dẫn)

| Artifact | Trạng thái | Đường dẫn |
|---|---|---|
| BA Spec | ⬜ | docs/tasks/specialty-doctor-list-ba-spec.md |
| Tech Design | ⬜ | docs/design/specialty-doctor-list-tech-design.md (Full / G nhiều hướng fix) |
| TL Review | ⬜ | docs/reviews/design-review-specialty-doctor-list.md (chỉ khi có action item; không thì ghi "inline") |
| API Spec | ⬜ | docs/api/specialty-doctor-list-api-spec.md (khi needs_api_detail) |
| DB Migration | ⬜ | backend/src/main/resources/db/migration/… (khi needs_db_detail) |
| UX Spec | ⬜ | docs/design/specialty-doctor-list-ux-spec.md (không bắt buộc) |
| Test cases | ⬜ | docs/tests/specialty-doctor-list-test-cases.md |

## Báo cáo (phiên con append cuối mỗi mốc: phase, việc xong, commit, test)

## Câu hỏi mở / Lệch spec (phiên con ghi vào đây VÀ báo điều phối — chưa giải quyết thì không đi tiếp)

---

### C-nho — Đặt lịch: ca theo cấu hình, chọn bác sĩ trong ca, khoa không bắt buộc (`booking-doctor-shift`)

**Phase**: `idle` ✅ ĐÓNG (2026-11-27).

**Thời gian**:

| Phase | Tổng | Chờ user | Làm việc |
|---|---|---|---|
| dev | 38p | 0p | 38p |
| **Cộng** | 38p | 0p | 38p |

## Artifacts Registry (⬜ chưa có · ✅ đã có — tác giả artifact đổi khi ghi xong, điền đường dẫn)

| Artifact | Trạng thái | Đường dẫn |
|---|---|---|
| BA Spec | ⬜ | docs/tasks/booking-doctor-shift-ba-spec.md |
| Tech Design | ⬜ | docs/design/booking-doctor-shift-tech-design.md (Full / G nhiều hướng fix) |
| TL Review | ⬜ | docs/reviews/design-review-booking-doctor-shift.md (chỉ khi có action item; không thì ghi "inline") |
| API Spec | ⬜ | docs/api/booking-doctor-shift-api-spec.md (khi needs_api_detail) |
| DB Migration | ⬜ | backend/src/main/resources/db/migration/… (khi needs_db_detail) |
| UX Spec | ⬜ | docs/design/booking-doctor-shift-ux-spec.md (không bắt buộc) |
| Test cases | ⬜ | docs/tests/booking-doctor-shift-test-cases.md |

## Báo cáo (phiên con append cuối mỗi mốc: phase, việc xong, commit, test)

## Câu hỏi mở / Lệch spec (phiên con ghi vào đây VÀ báo điều phối — chưa giải quyết thì không đi tiếp)

---

### C-nho — Trang chủ: số liệu thật + carousel bác sĩ hàng đầu (`homepage-doctors`)

**Phase**: `idle` ✅ ĐÓNG (2026-11-27).

**Thời gian**:

| Phase | Tổng | Chờ user | Làm việc |
|---|---|---|---|
| dev | 21p | 0p | 21p |
| **Cộng** | 21p | 0p | 21p |

## Artifacts Registry (⬜ chưa có · ✅ đã có — tác giả artifact đổi khi ghi xong, điền đường dẫn)

| Artifact | Trạng thái | Đường dẫn |
|---|---|---|
| BA Spec | ⬜ | docs/tasks/homepage-doctors-ba-spec.md |
| Tech Design | ⬜ | docs/design/homepage-doctors-tech-design.md (Full / G nhiều hướng fix) |
| TL Review | ⬜ | docs/reviews/design-review-homepage-doctors.md (chỉ khi có action item; không thì ghi "inline") |
| API Spec | ⬜ | docs/api/homepage-doctors-api-spec.md (khi needs_api_detail) |
| DB Migration | ⬜ | backend/src/main/resources/db/migration/… (khi needs_db_detail) |
| UX Spec | ⬜ | docs/design/homepage-doctors-ux-spec.md (không bắt buộc) |
| Test cases | ⬜ | docs/tests/homepage-doctors-test-cases.md |

## Báo cáo (phiên con append cuối mỗi mốc: phase, việc xong, commit, test)

## Câu hỏi mở / Lệch spec (phiên con ghi vào đây VÀ báo điều phối — chưa giải quyết thì không đi tiếp)

### Delta (C-nhỏ)
- V12: `staff.avatar_url`, ảnh mẫu Unsplash cho mọi bác sĩ, homepage.booking: bỏ subtitle mẫu + cam kết "Hủy/đổi lịch", đổi "Không cần tạo tài khoản" → "Đặt lịch chỉ bằng số điện thoại", stats `source` (specialties/doctors), `topDoctorIds` = 10 bác sĩ đầu. Idempotent, chỉ đổi chữ mẫu cũ.
- API mới `GET /api/public/doctors` (PublicDoctor: userId, fullName, degree, specialtyName, avatarUrl).
- Web: TopDoctors (dải cuộn ngang scroll-snap, hiện 4, lăn chuột cuộn ngang, không mũi tên) trong cột trái khối đặt lịch; thu nhỏ chữ/khoảng trống khối đầu; admin chọn nguồn số liệu + chọn bác sĩ hàng đầu.
- V13: cam kết "Đặt lịch chỉ bằng số điện thoại" → "Đặt lịch đơn giản", thêm "Có thể lựa chọn các bác sĩ hàng đầu".
- Chưa có: UI admin sửa ảnh bác sĩ.

## Báo cáo dev
- typecheck web OK, `mvnw compile` OK, V12 chạy thử BEGIN/ROLLBACK 2 lần (idempotent) rồi đã áp lên DB dev (v12).
- JUnit ClinicCatalogServiceTest + ClinicCatalogIntegrationTest đạt trên qa_homepage_doctors (DB mới, V1→V13 áp qua Flyway). Kiểm giao diện ở 1536/1900px.

---

### C-nho — Trang chủ bệnh nhân sau đăng nhập: avatar, đặt lịch cho mình/người khác (`patient-home`)

**Phase**: `idle` ✅ ĐÓNG (2026-11-28).

Bệnh nhân đăng nhập thấy trang chủ với avatar + menu tài khoản; đặt lịch cho mình (lấy thông tin tài khoản, có hộp xác nhận) hoặc cho người khác; ẩn cụm giới thiệu/chân trang; tag đầu cụm đặt lịch đổi thành câu lưu ý (V14).

**Thời gian**:

| Phase | Tổng | Chờ user | Làm việc |
|---|---|---|---|
| dev | 3p | 0p | 3p |
| code-review | 46p | 0p | 46p |
| **Cộng** | 49p | 0p | 49p |

## Artifacts Registry (⬜ chưa có · ✅ đã có — tác giả artifact đổi khi ghi xong, điền đường dẫn)

| Artifact | Trạng thái | Đường dẫn |
|---|---|---|
| BA Spec | ⬜ | docs/tasks/patient-home-ba-spec.md |
| Tech Design | ⬜ | docs/design/patient-home-tech-design.md (Full / G nhiều hướng fix) |
| TL Review | ⬜ | docs/reviews/design-review-patient-home.md (chỉ khi có action item; không thì ghi "inline") |
| API Spec | ⬜ | docs/api/patient-home-api-spec.md (khi needs_api_detail) |
| DB Migration | ⬜ | backend/src/main/resources/db/migration/… (khi needs_db_detail) |
| UX Spec | ⬜ | docs/design/patient-home-ux-spec.md (không bắt buộc) |
| Test cases | ⬜ | docs/tests/patient-home-test-cases.md |

## Báo cáo (phiên con append cuối mỗi mốc: phase, việc xong, commit, test)

## Câu hỏi mở / Lệch spec (phiên con ghi vào đây VÀ báo điều phối — chưa giải quyết thì không đi tiếp)

---

### C — Ảnh hồ sơ nhân viên/bệnh nhân, dialog hồ sơ bác sĩ cho bệnh nhân (`profile-photo`)

**Phase**: `idle` ✅ ĐÓNG (2026-11-28).

Ảnh hồ sơ cho nhân viên và từng hồ sơ bệnh nhân (V15, URL ảnh được kiểm); dialog hồ sơ bác sĩ công khai khi bấm ảnh ở trang chủ, không có tình trạng/email/SĐT.

**Thời gian**:

| Phase | Tổng | Chờ user | Làm việc |
|---|---|---|---|
| ba | 2p | 0p | 2p |
| tl-review | 0p | 0p | 0p |
| dev | 4p | 0p | 4p |
| code-review | 0p | 0p | 0p |
| qa-run | 25p | 0p | 25p |
| **Cộng** | 34p | 0p | 34p |

## Artifacts Registry (⬜ chưa có · ✅ đã có — tác giả artifact đổi khi ghi xong, điền đường dẫn)

| Artifact | Trạng thái | Đường dẫn |
|---|---|---|
| BA Spec | ⬜ | docs/tasks/profile-photo-ba-spec.md |
| Tech Design | ⬜ | docs/design/profile-photo-tech-design.md (Full / G nhiều hướng fix) |
| TL Review | ⬜ | docs/reviews/design-review-profile-photo.md (chỉ khi có action item; không thì ghi "inline") |
| API Spec | ⬜ | docs/api/profile-photo-api-spec.md (khi needs_api_detail) |
| DB Migration | ⬜ | backend/src/main/resources/db/migration/… (khi needs_db_detail) |
| UX Spec | ⬜ | docs/design/profile-photo-ux-spec.md (không bắt buộc) |
| Test cases | ⬜ | docs/tests/profile-photo-test-cases.md |

## Báo cáo (phiên con append cuối mỗi mốc: phase, việc xong, commit, test)

## Câu hỏi mở / Lệch spec (phiên con ghi vào đây VÀ báo điều phối — chưa giải quyết thì không đi tiếp)

---

### Full — Đặt bác sĩ từ dialog hồ sơ: lưu yêu cầu chờ xếp ca (`doctor-request`)

**Phase**: `idle` ✅ ĐÓNG (2026-11-28).

Đặt bác sĩ từ dialog hồ sơ: chọn ngày + buổi, xác nhận, lưu yêu cầu Chờ xếp ca (bảng doctor_request, V16); khách và bệnh nhân hai endpoint, chống trùng và tối đa 3 yêu cầu chờ mỗi SĐT.

**Thời gian**:

| Phase | Tổng | Chờ user | Làm việc |
|---|---|---|---|
| ba | 0p | 0p | 0p |
| design | 0p | 0p | 0p |
| tl-review | 0p | 0p | 0p |
| dev | 6p | 0p | 6p |
| code-review | 0p | 0p | 0p |
| qa-run | 7p | 0p | 7p |
| **Cộng** | 16p | 0p | 16p |

## Artifacts Registry (⬜ chưa có · ✅ đã có — tác giả artifact đổi khi ghi xong, điền đường dẫn)

| Artifact | Trạng thái | Đường dẫn |
|---|---|---|
| BA Spec | ⬜ | docs/tasks/doctor-request-ba-spec.md |
| Tech Design | ⬜ | docs/design/doctor-request-tech-design.md (Full / G nhiều hướng fix) |
| TL Review | ⬜ | docs/reviews/design-review-doctor-request.md (chỉ khi có action item; không thì ghi "inline") |
| API Spec | ⬜ | docs/api/doctor-request-api-spec.md (khi needs_api_detail) |
| DB Migration | ⬜ | backend/src/main/resources/db/migration/… (khi needs_db_detail) |
| UX Spec | ⬜ | docs/design/doctor-request-ux-spec.md (không bắt buộc) |
| Test cases | ⬜ | docs/tests/doctor-request-test-cases.md |

## Báo cáo (phiên con append cuối mỗi mốc: phase, việc xong, commit, test)

## Câu hỏi mở / Lệch spec (phiên con ghi vào đây VÀ báo điều phối — chưa giải quyết thì không đi tiếp)

---

### C — Ô mô tả triệu chứng ở form đặt lịch và đặt bác sĩ (`symptom-note`)

**Phase**: `idle` ✅ ĐÓNG (2026-11-28).

Ô mô tả triệu chứng (placeholder, không label) ở form đặt lịch và dialog Đặt bác sĩ này, lưu vào doctor_request.symptoms (V17); form gọn: bỏ label họ tên/SĐT, gạch ngang ngăn cách; trang đăng nhập: icon tiêu đề, bỏ label, tắt tự điền, mô tả làm tiêu đề (V18), tính năng dạng check.

**Thời gian**:

| Phase | Tổng | Chờ user | Làm việc |
|---|---|---|---|
| ba | 0p | 0p | 0p |
| dev | 2p | 0p | 2p |
| code-review | 0p | 0p | 0p |
| qa-run | 1g07 | 0p | 1g07 |
| **Cộng** | 1g10 | 0p | 1g10 |

## Artifacts Registry (⬜ chưa có · ✅ đã có — tác giả artifact đổi khi ghi xong, điền đường dẫn)

| Artifact | Trạng thái | Đường dẫn |
|---|---|---|
| BA Spec | ⬜ | docs/tasks/symptom-note-ba-spec.md |
| Tech Design | ⬜ | docs/design/symptom-note-tech-design.md (Full / G nhiều hướng fix) |
| TL Review | ⬜ | docs/reviews/design-review-symptom-note.md (chỉ khi có action item; không thì ghi "inline") |
| API Spec | ⬜ | docs/api/symptom-note-api-spec.md (khi needs_api_detail) |
| DB Migration | ⬜ | backend/src/main/resources/db/migration/… (khi needs_db_detail) |
| UX Spec | ⬜ | docs/design/symptom-note-ux-spec.md (không bắt buộc) |
| Test cases | ⬜ | docs/tests/symptom-note-test-cases.md |

## Báo cáo (phiên con append cuối mỗi mốc: phase, việc xong, commit, test)

## Câu hỏi mở / Lệch spec (phiên con ghi vào đây VÀ báo điều phối — chưa giải quyết thì không đi tiếp)

---

### Full — Menu Booking admin: danh sách lịch hẹn + đặt hộ khách (appointment) (`admin-booking`)

**Phase**: `idle` ✅ ĐÓNG (2026-11-28).

Menu Lịch hẹn (/admin/bookings) cho ADMIN + RECEPTIONIST: danh sách lọc/tìm/hủy, đặt hộ khách (bác sĩ + giờ tùy chọn; ca khám sinh lười từ phân ca, slot theo thời gian khám của khoa), tự chọn/dùng lại hồ sơ theo SĐT + họ tên. Migration V19, V20. 110 test backend pass trên qa_admin_booking, đã kiểm trên trình duyệt.

**Thời gian**:

| Phase | Tổng | Chờ user | Làm việc |
|---|---|---|---|
| ba | 8p | 0p | 8p |
| design | 1p | 0p | 1p |
| tl-review | 0p | 0p | 0p |
| dev | 9p | 0p | 9p |
| code-review | 6p | 0p | 6p |
| qa-run | 2g24 | 0p | 2g24 |
| **Cộng** | 2g51 | 0p | 2g51 |

## Artifacts Registry (⬜ chưa có · ✅ đã có — tác giả artifact đổi khi ghi xong, điền đường dẫn)

| Artifact | Trạng thái | Đường dẫn |
|---|---|---|
| BA Spec | ✅ | docs/tasks/admin-booking-ba-spec.md |
| Tech Design | ✅ | docs/design/admin-booking-tech-design.md (Full / G nhiều hướng fix) |
| TL Review | ✅ | docs/reviews/design-review-admin-booking.md (chỉ khi có action item; không thì ghi "inline") |
| API Spec | ⬜ | docs/api/admin-booking-api-spec.md (khi needs_api_detail) |
| DB Migration | ⬜ | backend/src/main/resources/db/migration/… (khi needs_db_detail) |
| UX Spec | ⬜ | docs/design/admin-booking-ux-spec.md (không bắt buộc) |
| Test cases | ⬜ | docs/tests/admin-booking-test-cases.md |

## Báo cáo (phiên con append cuối mỗi mốc: phase, việc xong, commit, test)

## Câu hỏi mở / Lệch spec (phiên con ghi vào đây VÀ báo điều phối — chưa giải quyết thì không đi tiếp)

---

### A — Sửa crash TopDoctors khi clientWidth=0 (`fix-topdoctors-range`)

**Phase**: `idle` ✅ ĐÓNG (2026-11-28).

**Thời gian**:

| Phase | Tổng | Chờ user | Làm việc |
|---|---|---|---|
| dev | 1p | 0p | 1p |
| code-review | 0p | 0p | 0p |
| **Cộng** | 1p | 0p | 1p |

## Artifacts Registry (⬜ chưa có · ✅ đã có — tác giả artifact đổi khi ghi xong, điền đường dẫn)

| Artifact | Trạng thái | Đường dẫn |
|---|---|---|
| BA Spec | ⬜ | docs/tasks/fix-topdoctors-range-ba-spec.md |
| Tech Design | ⬜ | docs/design/fix-topdoctors-range-tech-design.md (Full / G nhiều hướng fix) |
| TL Review | ⬜ | docs/reviews/design-review-fix-topdoctors-range.md (chỉ khi có action item; không thì ghi "inline") |
| API Spec | ⬜ | docs/api/fix-topdoctors-range-api-spec.md (khi needs_api_detail) |
| DB Migration | ⬜ | backend/src/main/resources/db/migration/… (khi needs_db_detail) |
| UX Spec | ⬜ | docs/design/fix-topdoctors-range-ux-spec.md (không bắt buộc) |
| Test cases | ⬜ | docs/tests/fix-topdoctors-range-test-cases.md |

## Báo cáo (phiên con append cuối mỗi mốc: phase, việc xong, commit, test)

## Câu hỏi mở / Lệch spec (phiên con ghi vào đây VÀ báo điều phối — chưa giải quyết thì không đi tiếp)

---

### B — Lịch hẹn admin: row gọn, cuộn vô hạn (`bookings-list-scroll`)

**Phase**: `idle` ✅ ĐÓNG (2026-11-28).

**Thời gian**:

| Phase | Tổng | Chờ user | Làm việc |
|---|---|---|---|
| dev | 4p | 0p | 4p |
| code-review | 0p | 0p | 0p |
| **Cộng** | 5p | 0p | 5p |

## Artifacts Registry (⬜ chưa có · ✅ đã có — tác giả artifact đổi khi ghi xong, điền đường dẫn)

| Artifact | Trạng thái | Đường dẫn |
|---|---|---|
| BA Spec | ⬜ | docs/tasks/bookings-list-scroll-ba-spec.md |
| Tech Design | ⬜ | docs/design/bookings-list-scroll-tech-design.md (Full / G nhiều hướng fix) |
| TL Review | ⬜ | docs/reviews/design-review-bookings-list-scroll.md (chỉ khi có action item; không thì ghi "inline") |
| API Spec | ⬜ | docs/api/bookings-list-scroll-api-spec.md (khi needs_api_detail) |
| DB Migration | ⬜ | backend/src/main/resources/db/migration/… (khi needs_db_detail) |
| UX Spec | ⬜ | docs/design/bookings-list-scroll-ux-spec.md (không bắt buộc) |
| Test cases | ⬜ | docs/tests/bookings-list-scroll-test-cases.md |

## Báo cáo (phiên con append cuối mỗi mốc: phase, việc xong, commit, test)

## Câu hỏi mở / Lệch spec (phiên con ghi vào đây VÀ báo điều phối — chưa giải quyết thì không đi tiếp)

---

### B — Dropdown Chuyên khoa tự mở khi chọn gợi ý SĐT (`fix-booking-autofill`)

**Phase**: `idle` ✅ ĐÓNG (2026-11-28).


---

### Full — Màn Lễ tân: Check-in, khách vãng lai, hàng đợi và xử lý yêu cầu đặt bác sĩ (`reception-desk`)

**Phase**: `idle` ✅ ĐÓNG (2026-11-28).

Màn Lễ tân (/admin/reception): 3 tab Tiếp đón hôm nay (check-in cấp STT theo ca, xếp bác sĩ lịch chưa chỉ định, khách vãng lai walk-in kèm cảnh báo tải ca, cập nhật nhanh CCCD/BHYT/dị ứng, đánh dấu NO_SHOW, hủy xin về sau check-in), Hàng đợi phòng khám (cảnh báo chờ lâu theo giờ server, đổi bác sĩ, view-only trạng thái bác sĩ) và Xử lý yêu cầu đặt bác sĩ (xếp lịch linh hoạt hoặc từ chối). Migration V21. 116/116 JUnit pass trên qa_reception_desk, đã kiểm trên Chrome.

**Thời gian**:

| Phase | Tổng | Chờ user | Làm việc |
|---|---|---|---|
| dev | 11p | 0p | 11p |
| **Cộng** | 11p | 0p | 11p |

---

| ba | 1g24 | 0p | 1g24 |
| design | 3p | 0p | 3p |
| tl-review | 1p | 0p | 1p |
| dev | 22p | 0p | 22p |
| code-review | 20p | 0p | 20p |
| qa-plan | 17p | 0p | 17p |
| **Cộng** | 2g30 | 0p | 2g30 |

## Artifacts Registry (⬜ chưa có · ✅ đã có — tác giả artifact đổi khi ghi xong, điền đường dẫn)

| Artifact | Trạng thái | Đường dẫn |
|---|---|---|
| BA Spec | ⬜ | docs/tasks/fix-booking-autofill-ba-spec.md |
| Tech Design | ⬜ | docs/design/fix-booking-autofill-tech-design.md (Full / G nhiều hướng fix) |
| TL Review | ⬜ | docs/reviews/design-review-fix-booking-autofill.md (chỉ khi có action item; không thì ghi "inline") |
| API Spec | ⬜ | docs/api/fix-booking-autofill-api-spec.md (khi needs_api_detail) |
| DB Migration | ⬜ | backend/src/main/resources/db/migration/… (khi needs_db_detail) |
| UX Spec | ⬜ | docs/design/fix-booking-autofill-ux-spec.md (không bắt buộc) |
| Test cases | ⬜ | docs/tests/fix-booking-autofill-test-cases.md |

## Báo cáo (phiên con append cuối mỗi mốc: phase, việc xong, commit, test)

## Câu hỏi mở / Lệch spec (phiên con ghi vào đây VÀ báo điều phối — chưa giải quyết thì không đi tiếp)

---

### full — Nối form đặt lịch trang chủ vào backend (`web-booking`)

**Phase**: `idle` ✅ ĐÓNG (2026-11-28).

**Thời gian**:

| Phase | Tổng | Chờ user | Làm việc |
|---|---|---|---|
| ba | 4p | 0p | 4p |
| design | 1p | 0p | 1p |
| tl-review | 0p | 0p | 0p |
| dev | 6p | 0p | 6p |
| code-review | 1p | 0p | 1p |
| qa-plan | 8p | 0p | 8p |
| **Cộng** | 22p | 0p | 22p |

## Artifacts Registry (⬜ chưa có · ✅ đã có — tác giả artifact đổi khi ghi xong, điền đường dẫn)

| Artifact | Trạng thái | Đường dẫn |
|---|---|---|
| BA Spec | ✅ | docs/tasks/web-booking-ba-spec.md |
| Tech Design | ✅ | docs/design/web-booking-tech-design.md (Full / G nhiều hướng fix) |
| TL Review | ✅ | docs/reviews/design-review-web-booking.md (chỉ khi có action item; không thì ghi "inline") |
| API Spec | — | không cần (TL không set needs_api_detail) |
| DB Migration | ✅ | backend/src/main/resources/db/migration/V21__appointment_web_channel_symptoms.sql |
| UX Spec | — | không làm |
| Test cases | ✅ | docs/tests/web-booking-test-cases.md |

## Báo cáo (phiên con append cuối mỗi mốc: phase, việc xong, commit, test)

- Solo. Code review (subagent) LGTM vòng 2 (vòng 1: thiếu unit test). QA: 53 test xanh trên DB `qa_web_booking` (WebBookingIntegrationTest 15 mới). Kiểm tay UI T1–T6 chưa làm. Nhánh `claude/web-booking-1e8a7c`, PR vào `main`.

## Câu hỏi mở / Lệch spec (phiên con ghi vào đây VÀ báo điều phối — chưa giải quyết thì không đi tiếp)

---

### B — Sidebar admin nền màu chủ đạo, chữ trắng (`admin-sidebar-color`)

**Phase**: `idle` ✅ ĐÓNG (2026-11-28).

**Thời gian**:

| Phase | Tổng | Chờ user | Làm việc |
|---|---|---|---|
| dev | 4p | 0p | 4p |
| **Cộng** | 4p | 0p | 4p |

## Artifacts Registry (⬜ chưa có · ✅ đã có — tác giả artifact đổi khi ghi xong, điền đường dẫn)

| Artifact | Trạng thái | Đường dẫn |
|---|---|---|
| BA Spec | ⬜ | docs/tasks/admin-sidebar-color-ba-spec.md |
| Tech Design | ⬜ | docs/design/admin-sidebar-color-tech-design.md (Full / G nhiều hướng fix) |
| TL Review | ⬜ | docs/reviews/design-review-admin-sidebar-color.md (chỉ khi có action item; không thì ghi "inline") |
| API Spec | ⬜ | docs/api/admin-sidebar-color-api-spec.md (khi needs_api_detail) |
| DB Migration | ⬜ | backend/src/main/resources/db/migration/… (khi needs_db_detail) |
| UX Spec | ⬜ | docs/design/admin-sidebar-color-ux-spec.md (không bắt buộc) |
| Test cases | ⬜ | docs/tests/admin-sidebar-color-test-cases.md |

## Báo cáo (phiên con append cuối mỗi mốc: phase, việc xong, commit, test)

---

| BA Spec | ✅ | docs/tasks/reception-desk-ba-spec.md |
| Tech Design | ✅ | docs/design/reception-desk-tech-design.md |
| TL Review | ✅ | docs/reviews/design-review-reception-desk.md |
| API Spec | ⬜ | docs/api/reception-desk-api-spec.md (khi needs_api_detail) |
| DB Migration | ✅ | backend/src/main/resources/db/migration/V22__reception_desk.sql |
| UX Spec | ⬜ | docs/design/reception-desk-ux-spec.md (không bắt buộc) |
| Test cases | ✅ | docs/tests/reception-desk-test-cases.md |

## Báo cáo (phiên con append cuối mỗi mốc: phase, việc xong, commit, test)

- 2026-11-28 · migration: `V22__reception_desk.sql` đã áp và kiểm chứng trên `qa_reception_desk` (đã drop) và DB dev `localhost:5435/medischedule` (4 cột mới trên `doctor_request`, 2 index `uq_appointment_shift_queue`, `idx_doctor_request_status_date`); môi trường prod chưa có.
- 2026-11-28 · code-review: Round 1 sửa 5 mục (khóa lưu khi đang tải hồ sơ, gom batch SQL khử N+1 ở `queue`/`shiftDoctors` + ưu tiên tên phòng của `shift`, fallback tên bác sĩ chưa phân ca, xóa trường hồ sơ cũ khi đổi SĐT, làm tròn phút cuối ca) → Round 2 LGTM (0 Critical/Major).
- 2026-11-28 · qa-run: PASSED — 116/116 JUnit tests xanh trên `qa_reception_desk` (đã xoá DB tạm), `npm --prefix web run typecheck` sạch, chạy thật trên Chrome tại `http://localhost:5175/admin/reception` với tài khoản `letan` đạt toàn bộ.

## Câu hỏi mở / Lệch spec (phiên con ghi vào đây VÀ báo điều phối — chưa giải quyết thì không đi tiếp)

---

### F — Nâng axios và react-router-dom vá CVE (`web-deps-cve`)

**Phase**: `idle` ✅ ĐÓNG (2026-11-29).

**Thời gian**:

| Phase | Tổng | Chờ user | Làm việc |
|---|---|---|---|
| design | 0p | 0p | 0p |
| dev | 2p | 0p | 2p |
| **Cộng** | 2p | 0p | 2p |

## Artifacts Registry (⬜ chưa có · ✅ đã có — tác giả artifact đổi khi ghi xong, điền đường dẫn)

| Artifact | Trạng thái | Đường dẫn |
|---|---|---|
| BA Spec | ⬜ | docs/tasks/web-deps-cve-ba-spec.md |
| Tech Design | ⬜ | docs/design/web-deps-cve-tech-design.md (Full / G nhiều hướng fix) |
| TL Review | ⬜ | docs/reviews/design-review-web-deps-cve.md (chỉ khi có action item; không thì ghi "inline") |
| API Spec | ⬜ | docs/api/web-deps-cve-api-spec.md (khi needs_api_detail) |
| DB Migration | ⬜ | backend/src/main/resources/db/migration/… (khi needs_db_detail) |
| UX Spec | ⬜ | docs/design/web-deps-cve-ux-spec.md (không bắt buộc) |
| Test cases | ⬜ | docs/tests/web-deps-cve-test-cases.md |

## Báo cáo (phiên con append cuối mỗi mốc: phase, việc xong, commit, test)

## Câu hỏi mở / Lệch spec (phiên con ghi vào đây VÀ báo điều phối — chưa giải quyết thì không đi tiếp)

### Plan (Flow F, Solo, user duyệt 2026-11-29)
- axios 1.7.7 → 1.21.1, react-router-dom 6.27.0 → 6.30.6 (giữ kiểu ghim version chính xác). Cùng major, không đổi code.
- Không nâng vite (esbuild advisory chỉ ảnh hưởng dev server; cần vite 7 = task riêng).
- Kiểm: npm run typecheck, npm run build, npm audit (còn đúng 1 moderate esbuild).

- dev+review: axios 1.21.1, react-router-dom 6.30.6 (@remix-run/router 1.23.4). typecheck OK, build OK. Audit còn 4 (vite high dev-server/launch-editor, esbuild, react-router moderate chỉ vá ở v7; app không navigate tới đường dẫn từ input). Review nhanh: chỉ lockfile/manifest, LGTM.

---

### F — Nâng vite 7 vá lỗ hổng dev server (`web-vite7`)

**Phase**: `idle` ✅ ĐÓNG (2026-11-29).

**Thời gian**:

| Phase | Tổng | Chờ user | Làm việc |
|---|---|---|---|
| design | 0p | 0p | 0p |
| dev | 1p | 0p | 1p |
| **Cộng** | 1p | 0p | 1p |

## Artifacts Registry (⬜ chưa có · ✅ đã có — tác giả artifact đổi khi ghi xong, điền đường dẫn)

| Artifact | Trạng thái | Đường dẫn |
|---|---|---|
| BA Spec | ⬜ | docs/tasks/web-vite7-ba-spec.md |
| Tech Design | ⬜ | docs/design/web-vite7-tech-design.md (Full / G nhiều hướng fix) |
| TL Review | ⬜ | docs/reviews/design-review-web-vite7.md (chỉ khi có action item; không thì ghi "inline") |
| API Spec | ⬜ | docs/api/web-vite7-api-spec.md (khi needs_api_detail) |
| DB Migration | ⬜ | backend/src/main/resources/db/migration/… (khi needs_db_detail) |
| UX Spec | ⬜ | docs/design/web-vite7-ux-spec.md (không bắt buộc) |
| Test cases | ⬜ | docs/tests/web-vite7-test-cases.md |

## Báo cáo (phiên con append cuối mỗi mốc: phase, việc xong, commit, test)

## Câu hỏi mở / Lệch spec (phiên con ghi vào đây VÀ báo điều phối — chưa giải quyết thì không đi tiếp)

### Plan (Flow F, Solo, user duyệt 2026-11-29)
- vite 5.4.10 → 7.3.8, @vitejs/plugin-react 4.3.3 → 5.2.0 (ghim chính xác). Node cần ^20.19 || >=22.12 (máy 24, CI 20.x mới nhất).
- vite.config.ts chỉ sửa nếu lỗi. Kiểm: typecheck, build, npm audit (vite/esbuild hết), dev server :5175 + proxy /api.
- react-router v7 không thuộc task này.

- dev+review: vite 7.3.8 (esbuild 0.28.2), plugin-react 5.2.0; vite.config.ts không cần sửa. typecheck+build OK (build 37s→8s). npm audit chỉ còn react-router moderate (cần v7, ngoài phạm vi). Dev server thử :5176: trang chủ render, /api/public/specialties qua proxy 200, console không lỗi. Review nhanh: chỉ manifest/lockfile, LGTM.

---

### F — Nâng react-router v7 (`web-react-router7`)

**Phase**: `idle` ✅ ĐÓNG (2026-11-29).

**Thời gian**:

| Phase | Tổng | Chờ user | Làm việc |
|---|---|---|---|
| design | 0p | 0p | 0p |
| dev | 2p | 0p | 2p |
| **Cộng** | 2p | 0p | 2p |

## Artifacts Registry (⬜ chưa có · ✅ đã có — tác giả artifact đổi khi ghi xong, điền đường dẫn)

| Artifact | Trạng thái | Đường dẫn |
|---|---|---|
| BA Spec | ⬜ | docs/tasks/web-react-router7-ba-spec.md |
| Tech Design | ⬜ | docs/design/web-react-router7-tech-design.md (Full / G nhiều hướng fix) |
| TL Review | ⬜ | docs/reviews/design-review-web-react-router7.md (chỉ khi có action item; không thì ghi "inline") |
| API Spec | ⬜ | docs/api/web-react-router7-api-spec.md (khi needs_api_detail) |
| DB Migration | ⬜ | backend/src/main/resources/db/migration/… (khi needs_db_detail) |
| UX Spec | ⬜ | docs/design/web-react-router7-ux-spec.md (không bắt buộc) |
| Test cases | ⬜ | docs/tests/web-react-router7-test-cases.md |

## Báo cáo (phiên con append cuối mỗi mốc: phase, việc xong, commit, test)

## Câu hỏi mở / Lệch spec (phiên con ghi vào đây VÀ báo điều phối — chưa giải quyết thì không đi tiếp)

### Plan (Flow F, Solo, user duyệt 2026-11-29)
- react-router-dom 6.30.6 → react-router 7.18.7 (ghim chính xác), gỡ react-router-dom.
- Đổi import 'react-router-dom' → 'react-router' ở 7 file src (guards, router, AdminRoutes, HomepageSettingsPage, AdminLayout, LoginPage, HomePage). Không đổi logic.
- Rủi ro v7: relativeSplatPath (Navigate to="bookings" trong /admin/*), startTransition. Kiểm: typecheck, build, audit sạch, dev server thử route.

- dev+review: react-router 7.18.7, gỡ react-router-dom; 7 file chỉ đổi import. typecheck+build OK, npm audit 0 lỗ hổng. Dev server thử (:5176, proxy tạm bỏ Origin vì CORS chỉ nhận :5175): route lạ→/login, /admin chưa login→/login, /register mở dialog, login admin→/admin/bookings, /admin→/admin/bookings (relativeSplatPath OK), mọi route admin render, <Link> client-side. Review nhanh: LGTM.

---

### full — Bệnh nhân: lịch sử đặt lịch, lịch sử khám, hồ sơ khám bệnh (`patient-history`)

**Phase**: `idle` ✅ ĐÓNG (2026-11-30).

Khu bệnh nhân web /me/*: lịch hẹn của tôi + tự hủy (hạn booking.cancel_before_hours), lịch sử khám, hồ sơ khám đã ký; V23 booked_by_user_id/cancelled_at, V24 dữ liệu mẫu. QA 111/111; UI hồ sơ khám có dữ liệu chưa chạy thật (tài khoản mẫu không có mật khẩu).

**Thời gian**:

| Phase | Tổng | Chờ user | Làm việc |
|---|---|---|---|
| ba | 7p | 0p | 7p |
| design | 2p | 0p | 2p |
| tl-review | 0p | 0p | 0p |
| dev | 24p | 0p | 24p |
| code-review | 7p | 0p | 7p |
| qa-run | 22p | 0p | 22p |
| **Cộng** | 1g04 | 0p | 1g04 |

## Artifacts Registry (⬜ chưa có · ✅ đã có — tác giả artifact đổi khi ghi xong, điền đường dẫn)

| Artifact | Trạng thái | Đường dẫn |
|---|---|---|
| BA Spec | ✅ | docs/tasks/patient-history-ba-spec.md |
| Tech Design | ✅ | docs/design/patient-history-tech-design.md (Full / G nhiều hướng fix) |
| TL Review | ✅ | docs/reviews/design-review-patient-history.md |
| API Spec | ⬜ | docs/api/patient-history-api-spec.md (khi needs_api_detail) |
| DB Migration | ⬜ | backend/src/main/resources/db/migration/… (khi needs_db_detail) |
| UX Spec | ⬜ | docs/design/patient-history-ux-spec.md (không bắt buộc) |
| Test cases | ✅ | docs/tests/patient-history-test-cases.md (kịch bản: docs/tests/patient-history-test-plan.md) |

## Báo cáo (phiên con append cuối mỗi mốc: phase, việc xong, commit, test)

- 2026-11-30 qa-run (ph-qa): docs/tests/patient-history-test-cases.md — 111 test, 110 pass / 1 fail (OI-1: V24 trên DB mới không có bác sĩ mẫu); 12 test QA thêm vào PatientAreaIntegrationTest; chạy thật 14 luồng đạt, phần hồ sơ khám chưa chạy thật (tài khoản mẫu chưa có mật khẩu trên DB dev). Verdict FAILED.

## Câu hỏi mở / Lệch spec (phiên con ghi vào đây VÀ báo điều phối — chưa giải quyết thì không đi tiếp)

## Ghi chú
- 2026-11-30: user chọn Full Pipeline nhưng duyệt mockup trước. Mockup (3 màn): https://claude.ai/artifact/YBcGH6jfQ5L7TVNmTU3jpC — chờ duyệt rồi mới vào phase ba.
- 2026-11-30: TL APPROVED (7 action items). Session dev: local_33e3cbd2-8cf3-43af-9b73-85644c474f01 (ph-dev), session QA: local_c7da2a85-439e-49bc-b2dd-a63f9979a236 (ph-qa).

---

### B — Đưa Lịch hẹn của tôi / Lịch sử khám lên thanh điều hướng trang chủ (`patient-nav`)

**Phase**: `idle` ✅ ĐÓNG (2026-11-30).

Flow B: đưa Lịch hẹn của tôi / Lịch sử khám từ menu tài khoản lên thanh điều hướng trang chủ (bệnh nhân đã đăng nhập); mục thanh trên không xuống dòng.

**Thời gian**:

| Phase | Tổng | Chờ user | Làm việc |
|---|---|---|---|
| dev | 1p | 0p | 1p |
| **Cộng** | 1p | 0p | 1p |

## Artifacts Registry (⬜ chưa có · ✅ đã có — tác giả artifact đổi khi ghi xong, điền đường dẫn)

| Artifact | Trạng thái | Đường dẫn |
|---|---|---|
| BA Spec | ⬜ | docs/tasks/patient-nav-ba-spec.md |
| Tech Design | ⬜ | docs/design/patient-nav-tech-design.md (Full / G nhiều hướng fix) |
| TL Review | ⬜ | docs/reviews/design-review-patient-nav.md (chỉ khi có action item; không thì ghi "inline") |
| API Spec | ⬜ | docs/api/patient-nav-api-spec.md (khi needs_api_detail) |
| DB Migration | ⬜ | backend/src/main/resources/db/migration/… (khi needs_db_detail) |
| UX Spec | ⬜ | docs/design/patient-nav-ux-spec.md (không bắt buộc) |
| Test cases | ⬜ | docs/tests/patient-nav-test-cases.md |

## Báo cáo (phiên con append cuối mỗi mốc: phase, việc xong, commit, test)

## Câu hỏi mở / Lệch spec (phiên con ghi vào đây VÀ báo điều phối — chưa giải quyết thì không đi tiếp)

---

### C — Giới hạn lịch chờ chỉ đếm lịch từ hôm nay + thông báo rõ hơn (`pending-limit`)

**Phase**: `idle` ✅ ĐÓNG (2026-11-30).

C-nhỏ: giới hạn lịch chờ theo SĐT chỉ đếm lịch Đã đặt từ hôm nay (countPendingFrom); khách/bệnh nhân tự đặt nhận thông báo nói rõ có thể gồm lịch phòng khám đặt hộ, liên hệ phòng khám. Unit + 4 lớp integration xanh.

**Thời gian**:

| Phase | Tổng | Chờ user | Làm việc |
|---|---|---|---|
| ba | 3p | 0p | 3p |
| **Cộng** | 3p | 0p | 3p |

## Artifacts Registry (⬜ chưa có · ✅ đã có — tác giả artifact đổi khi ghi xong, điền đường dẫn)

| Artifact | Trạng thái | Đường dẫn |
|---|---|---|
| BA Spec | ⬜ | docs/tasks/pending-limit-ba-spec.md |
| Tech Design | ⬜ | docs/design/pending-limit-tech-design.md (Full / G nhiều hướng fix) |
| TL Review | ⬜ | docs/reviews/design-review-pending-limit.md (chỉ khi có action item; không thì ghi "inline") |
| API Spec | ⬜ | docs/api/pending-limit-api-spec.md (khi needs_api_detail) |
| DB Migration | ⬜ | backend/src/main/resources/db/migration/… (khi needs_db_detail) |
| UX Spec | ⬜ | docs/design/pending-limit-ux-spec.md (không bắt buộc) |
| Test cases | ⬜ | docs/tests/pending-limit-test-cases.md |

## Báo cáo (phiên con append cuối mỗi mốc: phase, việc xong, commit, test)

## Câu hỏi mở / Lệch spec (phiên con ghi vào đây VÀ báo điều phối — chưa giải quyết thì không đi tiếp)

---

### C — Giới hạn lịch chờ theo ngày khám + tổng 100 mỗi SĐT (`pending-per-day`)

**Phase**: `idle` ✅ ĐÓNG (2026-11-30).

C: giới hạn lịch chờ theo SĐT đổi thành tối đa booking.max_pending_per_phone (2) lịch Đã đặt trong cùng một ngày khám, không giới hạn tổng; V25 cập nhật mô tả cài đặt; thông báo nêu ngày + gợi ý chọn ngày khác. Unit + 4 lớp integration xanh.

**Thời gian**:

| Phase | Tổng | Chờ user | Làm việc |
|---|---|---|---|
| ba | 0p | 0p | 0p |
| dev | 2p | 0p | 2p |
| **Cộng** | 3p | 0p | 3p |

## Artifacts Registry (⬜ chưa có · ✅ đã có — tác giả artifact đổi khi ghi xong, điền đường dẫn)

| Artifact | Trạng thái | Đường dẫn |
|---|---|---|
| BA Spec | ⬜ | docs/tasks/pending-per-day-ba-spec.md |
| Tech Design | ⬜ | docs/design/pending-per-day-tech-design.md (Full / G nhiều hướng fix) |
| TL Review | ⬜ | docs/reviews/design-review-pending-per-day.md (chỉ khi có action item; không thì ghi "inline") |
| API Spec | ⬜ | docs/api/pending-per-day-api-spec.md (khi needs_api_detail) |
| DB Migration | ⬜ | backend/src/main/resources/db/migration/… (khi needs_db_detail) |
| UX Spec | ⬜ | docs/design/pending-per-day-ux-spec.md (không bắt buộc) |
| Test cases | ⬜ | docs/tests/pending-per-day-test-cases.md |

## Báo cáo (phiên con append cuối mỗi mốc: phase, việc xong, commit, test)

## Câu hỏi mở / Lệch spec (phiên con ghi vào đây VÀ báo điều phối — chưa giải quyết thì không đi tiếp)

---

### C — Bệnh nhân tự đổi lịch hẹn (`patient-reschedule`)

**Phase**: `idle` ✅ ĐÓNG (2026-11-30).

Flow C: bệnh nhân tự đổi lịch (ngày/buổi/bác sĩ hoặc chuyên khoa, giữ mã lịch, tối đa 2 lần, hạn như hạn hủy); tách assignSchedule dùng chung với đặt mới; lễ tân thấy số lần đổi; hộp đổi lịch dùng dải ngày/ô buổi của form đặt lịch, khóa buổi hiện tại. QA 123/123; chưa chạy thật ca đổi sang bác sĩ (DB dev chưa có bác sĩ trực).

**Thời gian**:

| Phase | Tổng | Chờ user | Làm việc |
|---|---|---|---|
| ba | 5p | 0p | 5p |
| tl-review | 0p | 0p | 0p |
| dev | 8p | 0p | 8p |
| code-review | 2p | 0p | 2p |
| qa-run | 12p | 0p | 12p |
| **Cộng** | 29p | 0p | 29p |

## Artifacts Registry (⬜ chưa có · ✅ đã có — tác giả artifact đổi khi ghi xong, điền đường dẫn)

| Artifact | Trạng thái | Đường dẫn |
|---|---|---|
| BA Spec | ⬜ | docs/tasks/patient-reschedule-ba-spec.md |
| Tech Design | ⬜ | docs/design/patient-reschedule-tech-design.md (Full / G nhiều hướng fix) |
| TL Review | ⬜ | docs/reviews/design-review-patient-reschedule.md (chỉ khi có action item; không thì ghi "inline") |
| API Spec | ⬜ | docs/api/patient-reschedule-api-spec.md (khi needs_api_detail) |
| DB Migration | ⬜ | backend/src/main/resources/db/migration/… (khi needs_db_detail) |
| UX Spec | ⬜ | docs/design/patient-reschedule-ux-spec.md (không bắt buộc) |
| Test cases | ⬜ | docs/tests/patient-reschedule-test-cases.md |

## Báo cáo (phiên con append cuối mỗi mốc: phase, việc xong, commit, test)

## Câu hỏi mở / Lệch spec (phiên con ghi vào đây VÀ báo điều phối — chưa giải quyết thì không đi tiếp)

---

### C — Bỏ hồ sơ người thân: mỗi tài khoản một hồ sơ, đặt hộ có SĐT = BN riêng (`remove-patient-relatives`)

**Phase**: `idle` ✅ ĐÓNG (2026-11-30).

**Thời gian**:

| Phase | Tổng | Chờ user | Làm việc |
|---|---|---|---|
| ba | 3p | 0p | 3p |
| tl-review | 1p | 0p | 1p |
| dev | 16p | 0p | 16p |
| qa-run | 4p | 0p | 4p |
| **Cộng** | 26p | 0p | 26p |

## Artifacts Registry (⬜ chưa có · ✅ đã có — tác giả artifact đổi khi ghi xong, điền đường dẫn)

| Artifact | Trạng thái | Đường dẫn |
|---|---|---|
| BA Spec | ✅ | docs/tasks/remove-patient-relatives-ba-spec.md |
| Tech Design | ✅ | docs/design/remove-patient-relatives-tech-design.md |
| TL Review | ✅ | docs/reviews/design-review-remove-patient-relatives.md |
| API Spec | ⬜ | docs/api/remove-patient-relatives-api-spec.md (khi needs_api_detail) |
| DB Migration | ✅ | backend/src/main/resources/db/migration/V26__remove_patient_relation.sql |
| UX Spec | ⬜ | docs/design/remove-patient-relatives-ux-spec.md (không bắt buộc) |
| Test cases | ⬜ | docs/tests/remove-patient-relatives-test-cases.md |

## Báo cáo (phiên con append cuối mỗi mốc: phase, việc xong, commit, test)

## Câu hỏi mở / Lệch spec (phiên con ghi vào đây VÀ báo điều phối — chưa giải quyết thì không đi tiếp)

---

### full — Ảnh chứng chỉ, bằng cấp nhân viên + làm lại dialog hồ sơ (`staff-credentials`)

**Phase**: `idle` ✅ ĐÓNG (2026-11-30).

Admin thêm/xem/xoá ảnh, PDF chứng chỉ và bằng cấp nhân viên (MinIO riêng tư, chỉ admin), V27 staff_document; dialog hồ sơ nhân viên thiết kế lại. QA 64/64, chạy thật đạt.

**Thời gian**:

| Phase | Tổng | Chờ user | Làm việc |
|---|---|---|---|
| ba | 2p | 0p | 2p |
| design | 1p | 0p | 1p |
| tl-review | 0p | 0p | 0p |
| dev | 7p | 0p | 7p |
| code-review | 2p | 0p | 2p |
| qa-run | 21p | 0p | 21p |
| **Cộng** | 35p | 0p | 35p |

## Artifacts Registry (⬜ chưa có · ✅ đã có — tác giả artifact đổi khi ghi xong, điền đường dẫn)

| Artifact | Trạng thái | Đường dẫn |
|---|---|---|
| BA Spec | ⬜ | docs/tasks/staff-credentials-ba-spec.md |
| Tech Design | ⬜ | docs/design/staff-credentials-tech-design.md (Full / G nhiều hướng fix) |
| TL Review | ⬜ | docs/reviews/design-review-staff-credentials.md (chỉ khi có action item; không thì ghi "inline") |
| API Spec | ⬜ | docs/api/staff-credentials-api-spec.md (khi needs_api_detail) |
| DB Migration | ⬜ | backend/src/main/resources/db/migration/… (khi needs_db_detail) |
| UX Spec | ⬜ | docs/design/staff-credentials-ux-spec.md (không bắt buộc) |
| Test cases | ⬜ | docs/tests/staff-credentials-test-cases.md |

## Báo cáo (phiên con append cuối mỗi mốc: phase, việc xong, commit, test)

- 2026-11-30 dev (session con): implement xong, CHƯA commit. Backend: V27__staff_document.sql, StaffDocument/StaffDocumentType, StaffDocumentRepository, StaffDocumentService (service riêng thay vì nhồi vào ClinicCatalogService 469 dòng — không đổi constructor/test cũ), AdminStaffDocumentController (4 endpoint, ADMIN ở class), ClinicDtos (+StaffDocumentRequest/Response), StorageService (+uploadPrivate/delete), GlobalExceptionHandler (MaxUploadSizeExceeded → 400 DOCUMENT_TOO_LARGE), application.yml 10MB/11MB. Lỗi type/name ở controller qua @Valid @ModelAttribute → VALIDATION_ERROR kèm fields (ApiException không có fields, common ngoài phạm vi). Web: api.ts (+documentsApi), StaffProfileDialog (viết lại thân, 720px), StaffProfileHeader, StaffDocumentsSection (lưới + AddDocumentModal), profileShared (InfoTable thêm prop column), admin.css (.staff-profile-*, .staff-doc-*).
  Test: unit StaffDocumentServiceTest 10, StorageServiceTest 5 (có ảnh trang chủ vẫn chặn 5 MB — AI#5), ClinicCatalogServiceTest 20, AvatarUrlValidationTest 8: xanh. npm run typecheck sạch. ClinicCatalogIntegrationTest trên qa_staff_credentials: V27 áp OK, nhưng context đỏ do `patient.relation` (V26 của task remove-patient-relatives đang dở, entity Patient còn cột) — không phải do task này; đã đối chiếu tay cột staff_document với entity. Chưa chạy thật trên trình duyệt.

- 2026-11-30 dev nit (sau CR LGTM): ImageThumb hiện ô lỗi khi tải blob hỏng; documentsApi.fileBlob đọc body lỗi Blob thành JSON (errorMessage đúng); tab PDF đặt opener=null; FileController.get chặn key không bắt đầu site/ hoặc chứa .. (404 FILE_NOT_FOUND) + FileControllerTest 2. Unit 45/45 xanh, typecheck sạch. ClinicCatalogIntegrationTest trên qa_staff_credentials (tạo lại): context lên, validate schema qua (gồm staff_document); 32 lỗi ở clean() có sẵn — DELETE FROM shift vướng FK appointment từ dữ liệu mock migration, không do task này. Chưa commit.

## Câu hỏi mở / Lệch spec (phiên con ghi vào đây VÀ báo điều phối — chưa giải quyết thì không đi tiếp)

---

### C — Cài đặt > Bảng giá: giá dịch vụ khám + phí chỉ định bác sĩ theo khoa, áp vào đặt lịch (`price-list`)

**Phase**: `idle` ✅ ĐÓNG (2026-11-30).

**Thời gian**:

| Phase | Tổng | Chờ user | Làm việc |
|---|---|---|---|
| ba | 4p | 0p | 4p |
| tl-review | 1p | 0p | 1p |
| dev | 15p | 0p | 15p |
| qa-run | 1p | 0p | 1p |
| **Cộng** | 23p | 0p | 23p |

## Artifacts Registry (⬜ chưa có · ✅ đã có — tác giả artifact đổi khi ghi xong, điền đường dẫn)

| Artifact | Trạng thái | Đường dẫn |
|---|---|---|
| BA Spec | ✅ | docs/tasks/price-list-ba-spec.md |
| Tech Design | ⬜ | docs/design/price-list-tech-design.md (Full / G nhiều hướng fix) |
| TL Review | ✅ | docs/reviews/design-review-price-list.md (chỉ khi có action item; không thì ghi "inline") |
| API Spec | ⬜ | docs/api/price-list-api-spec.md (khi needs_api_detail) |
| DB Migration | ✅ | backend/src/main/resources/db/migration/V28__service_price_list.sql (khi needs_db_detail) |
| UX Spec | ⬜ | docs/design/price-list-ux-spec.md (không bắt buộc) |
| Test cases | ✅ | docs/tests/price-list-test-cases.md |

## Báo cáo (phiên con append cuối mỗi mốc: phase, việc xong, commit, test)

## Câu hỏi mở / Lệch spec (phiên con ghi vào đây VÀ báo điều phối — chưa giải quyết thì không đi tiếp)

- 2026-11-30 dev+review+qa: BE billing (PriceListService, /api/admin/services, /api/public/designation-fees), V28, booking gán designationFee; FE admin/pricing + phí trong BookingWidget/RescheduleDialog/BookingCreateDialog. Code review LGTM. Unit test xanh, typecheck sạch, QA UI/API trên qa_price_list đạt (docs/tests/price-list-test-cases.md).

---

### C — Gộp phí khám + phí chỉ định bác sĩ thành 1 mục/khoa (2 cột giá) (`modify-price-list-specialty-fee`)

**Phase**: `idle` ✅ ĐÓNG (2026-11-30).

Bảng giá tách 2 tab: Theo chuyên khoa (mỗi khoa 1 dòng phí khám + phí chỉ định, lưu một lần, ô trống = không thu) và Dịch vụ khác (LAB + phí khám dùng chung). V30 ràng buộc mỗi khoa một phí khám. User kiểm tay, chưa chạy test Maven.

**Thời gian**:

| Phase | Tổng | Chờ user | Làm việc |
|---|---|---|---|
| ba | 3p | 0p | 3p |
| tl-review | 1p | 0p | 1p |
| dev | 5p | 0p | 5p |
| code-review | 0p | 0p | 0p |
| qa-run | 7p | 0p | 7p |
| **Cộng** | 18p | 0p | 18p |

## Artifacts Registry (⬜ chưa có · ✅ đã có — tác giả artifact đổi khi ghi xong, điền đường dẫn)

| Artifact | Trạng thái | Đường dẫn |
|---|---|---|
| BA Spec | ✅ | docs/tasks/modify-price-list-specialty-fee-ba-spec.md |
| Tech Design | ✅ | docs/design/modify-price-list-specialty-fee-tech-design.md (Full / G nhiều hướng fix) |
| TL Review | ✅ | docs/reviews/design-review-modify-price-list-specialty-fee.md (chỉ khi có action item; không thì ghi "inline") |
| API Spec | ⬜ | docs/api/modify-price-list-specialty-fee-api-spec.md (khi needs_api_detail) |
| DB Migration | ⬜ | backend/alembic/versions/… (khi needs_db_detail) |
| UX Spec | ⬜ | docs/design/modify-price-list-specialty-fee-ux-spec.md (không bắt buộc) |
| Test cases | ⬜ | docs/tests/modify-price-list-specialty-fee-test-cases.md |

## Báo cáo (phiên con append cuối mỗi mốc: phase, việc xong, commit, test)

## Câu hỏi mở / Lệch spec (phiên con ghi vào đây VÀ báo điều phối — chưa giải quyết thì không đi tiếp)

---

### Full — Bỏ cụm lọc Lịch sử khám + đánh giá lượt khám (dịch vụ, bác sĩ) (`visit-review`)

**Phase**: `idle` ✅ ĐÓNG (2026-11-30).

Lịch sử khám: bỏ cụm lọc; bệnh nhân đánh giá lượt khám (sao dịch vụ + sao bác sĩ + nhận xét, hạn 30 ngày, không sửa) qua bảng feedback (V31) và /api/patient/visit-reviews. Test 52/52, chạy thật 22/23 (TC-20 phủ bằng test tự động). KB chưa có domain nên bỏ distill.

**Thời gian**:

| Phase | Tổng | Chờ user | Làm việc |
|---|---|---|---|
| ba | 9p | 0p | 9p |
| design | 1p | 0p | 1p |
| tl-review | 0p | 0p | 0p |
| dev | 4p | 0p | 4p |
| code-review | 1p | 0p | 1p |
| qa-plan | 0p | 0p | 0p |
| qa-run | 13p | 0p | 13p |
| **Cộng** | 31p | 0p | 31p |

## Artifacts Registry (⬜ chưa có · ✅ đã có — tác giả artifact đổi khi ghi xong, điền đường dẫn)

| Artifact | Trạng thái | Đường dẫn |
|---|---|---|
| BA Spec | ✅ | docs/tasks/visit-review-ba-spec.md |
| Tech Design | ✅ | docs/design/visit-review-tech-design.md (Full / G nhiều hướng fix) |
| TL Review | ✅ | docs/reviews/design-review-visit-review.md (chỉ khi có action item; không thì ghi "inline") |
| API Spec | ⬜ | docs/api/visit-review-api-spec.md (khi needs_api_detail) |
| DB Migration | ⬜ | backend/src/main/resources/db/migration/… (khi needs_db_detail) |
| UX Spec | ⬜ | docs/design/visit-review-ux-spec.md (không bắt buộc) |
| Test cases | ✅ | docs/tests/visit-review-test-cases.md |

## Báo cáo (phiên con append cuối mỗi mốc: phase, việc xong, commit, test)

- dev DONE | commit 80d4dcf (nhánh claude/visit-review-b0faa4, worktree .claude/worktrees/visit-review-b0faa4) | unit VisitReviewServiceTest 10/10 + EmrServiceTest 12/12 pass, web typecheck OK | chưa chạy tích hợp / chưa kiểm trình duyệt (cần áp V31)
- qa-run | commit 7d727f6 (VisitReviewIntegrationTest 11 test + báo cáo docs/tests/visit-review-test-cases.md) | 52/52 pass (VRIT 11, PAI 19, VRST 10, EST 12) trên qa_visit_review; typecheck OK | Chạy thật: backend worktree :8095 đã áp V31 lên DB dev, web :5176; TC-04/05 đạt; UI đánh giá (TC-01/02/06–20) chưa kiểm — không đăng nhập được tài khoản mẫu V24 (đặt lại password_hash bị chặn quyền)
- qa-run (lượt 2) | commit 52d798e | chạy thật 22/23 TC đạt trên app dev bản worktree (V31): danh sách, hộp đánh giá, lỗi thiếu sao, mất mạng, gửi thành công, 409 tab cũ, chỉ đọc, 360px, letan; TC-20 chỉ phủ tự động; 1 nit nhãn "Bác sĩ BS."; đã dừng :8095/:5176, xoá file tạm

## Câu hỏi mở / Lệch spec (phiên con ghi vào đây VÀ báo điều phối — chưa giải quyết thì không đi tiếp)
- 2026-11-30T15:51:51+07:00 | code-review | LGTM (phiên task + subagent code-reviewer), 0 Critical/Major; 3 nit không chặn. Gửi DUYỆT cho QA.

---

### B — Thu gọn header trang bệnh nhân (`patient-head-compact`)

**Phase**: `idle` ✅ ĐÓNG (2026-11-30).

**Thời gian**:

| Phase | Tổng | Chờ user | Làm việc |
|---|---|---|---|
| dev | 4p | 0p | 4p |
| **Cộng** | 4p | 0p | 4p |

## Artifacts Registry (⬜ chưa có · ✅ đã có — tác giả artifact đổi khi ghi xong, điền đường dẫn)

| Artifact | Trạng thái | Đường dẫn |
|---|---|---|
| BA Spec | ⬜ | docs/tasks/patient-head-compact-ba-spec.md |
| Tech Design | ⬜ | docs/design/patient-head-compact-tech-design.md (Full / G nhiều hướng fix) |
| TL Review | ⬜ | docs/reviews/design-review-patient-head-compact.md (chỉ khi có action item; không thì ghi "inline") |
| API Spec | ⬜ | docs/api/patient-head-compact-api-spec.md (khi needs_api_detail) |
| DB Migration | ⬜ | backend/src/main/resources/db/migration/… (khi needs_db_detail) |
| UX Spec | ⬜ | docs/design/patient-head-compact-ux-spec.md (không bắt buộc) |
| Test cases | ⬜ | docs/tests/patient-head-compact-test-cases.md |

## Báo cáo (phiên con append cuối mỗi mốc: phase, việc xong, commit, test)

## Câu hỏi mở / Lệch spec (phiên con ghi vào đây VÀ báo điều phối — chưa giải quyết thì không đi tiếp)

---

### B — Đặt cho người khác: bỏ gợi ý SĐT, mặc định SĐT tài khoản (`booking-other-phone`)

**Phase**: `idle` ✅ ĐÓNG (2026-11-30).

**Thời gian**:

| Phase | Tổng | Chờ user | Làm việc |
|---|---|---|---|
| dev | 1p | 0p | 1p |
| **Cộng** | 1p | 0p | 1p |

## Artifacts Registry (⬜ chưa có · ✅ đã có — tác giả artifact đổi khi ghi xong, điền đường dẫn)

| Artifact | Trạng thái | Đường dẫn |
|---|---|---|
| BA Spec | ⬜ | docs/tasks/booking-other-phone-ba-spec.md |
| Tech Design | ⬜ | docs/design/booking-other-phone-tech-design.md (Full / G nhiều hướng fix) |
| TL Review | ⬜ | docs/reviews/design-review-booking-other-phone.md (chỉ khi có action item; không thì ghi "inline") |
| API Spec | ⬜ | docs/api/booking-other-phone-api-spec.md (khi needs_api_detail) |
| DB Migration | ⬜ | backend/src/main/resources/db/migration/… (khi needs_db_detail) |
| UX Spec | ⬜ | docs/design/booking-other-phone-ux-spec.md (không bắt buộc) |
| Test cases | ⬜ | docs/tests/booking-other-phone-test-cases.md |

## Báo cáo (phiên con append cuối mỗi mốc: phase, việc xong, commit, test)

## Câu hỏi mở / Lệch spec (phiên con ghi vào đây VÀ báo điều phối — chưa giải quyết thì không đi tiếp)

---

### C — Tab Hồ sơ bệnh án ở khu /me: thông tin y tế cá nhân tự sửa + tổng hợp bệnh án (`patient-medical-profile`)

**Phase**: `idle` ✅ ĐÓNG (2026-11-30).

**Thời gian**:

| Phase | Tổng | Chờ user | Làm việc |
|---|---|---|---|
| ba | 5p | 0p | 5p |
| tl-review | 1p | 0p | 1p |
| dev | 13p | 0p | 13p |
| code-review | 7p | 0p | 7p |
| qa-run | 1p | 0p | 1p |
| **Cộng** | 29p | 0p | 29p |

## Artifacts Registry (⬜ chưa có · ✅ đã có — tác giả artifact đổi khi ghi xong, điền đường dẫn)

| Artifact | Trạng thái | Đường dẫn |
|---|---|---|
| BA Spec | ✅ | docs/tasks/patient-medical-profile-ba-spec.md |
| Tech Design | ✅ | docs/design/patient-medical-profile-tech-design.md (Full / G nhiều hướng fix) |
| TL Review | ✅ | docs/reviews/design-review-patient-medical-profile.md (chỉ khi có action item; không thì ghi "inline") |
| API Spec | ⬜ | docs/api/patient-medical-profile-api-spec.md (khi needs_api_detail) |
| DB Migration | ⬜ | backend/src/main/resources/db/migration/… (khi needs_db_detail) |
| UX Spec | ⬜ | docs/design/patient-medical-profile-ux-spec.md (không bắt buộc) |
| Test cases | ✅ (unit PatientServiceTest + PatientAreaIntegrationTest) | docs/tests/patient-medical-profile-test-cases.md |

## Báo cáo (phiên con append cuối mỗi mốc: phase, việc xong, commit, test)

## Câu hỏi mở / Lệch spec (phiên con ghi vào đây VÀ báo điều phối — chưa giải quyết thì không đi tiếp)
- 2026-11-30 dev+qa: BE compile, web typecheck; PatientServiceTest 15, PatientAreaIntegrationTest 19, EmrServiceTest 12 pass (worktree cô lập, DB qa_patient_medical_profile). Code review subagent: LGTM (2 nit đã sửa). Mock V32 + V35 (tài khoản 0396777333/12345678) đã áp DB dev. Lưu ý: V33/V34 của follow-up-reminder cũng bị áp lên DB dev khi chạy backend kiểm thử (cây làm việc dùng chung).

---

### full — Nhắc tái khám: danh sách BN đến hạn tái khám + gửi thông báo (`follow-up-reminder`)

**Phase**: `idle` ✅ ĐÓNG (2026-11-30).

Nhắc tái khám: menu /admin/follow-ups (ADMIN+RECEPTIONIST) liệt kê bệnh nhân đến hạn tái khám theo bệnh án ký gần nhất, chưa đặt lịch sau; gửi thông báo IN_APP (chọn hoặc tất cả, gửi lại có xác nhận); chuông thông báo ở /me, nút Đặt lịch điền sẵn ngày qua router state. Bảng notification thêm IN_APP/type/ref_id/payload/read_at (V36), mock V37 (đổi từ V33/V34 vì main đã có V35). Q1: V26 bỏ relation nên bỏ phần hồ sơ người thân. Test 64/64, code review LGTM; chưa kiểm UI chuông (AC-23/24/28) và menu admin (AC-01). Kèm sửa WebBookingIntegrationTest sót dữ liệu SĐT 0977000555.

**Thời gian**:

| Phase | Tổng | Chờ user | Làm việc |
|---|---|---|---|
| ba | 2p | 0p | 2p |
| design | 2p | 0p | 2p |
| tl-review | 0p | 0p | 0p |
| dev | 14p | 0p | 14p |
| code-review | 4p | 0p | 4p |
| qa-run | 23p | 0p | 23p |
| **Cộng** | 48p | 0p | 47p |

## Artifacts Registry (⬜ chưa có · ✅ đã có — tác giả artifact đổi khi ghi xong, điền đường dẫn)

| Artifact | Trạng thái | Đường dẫn |
|---|---|---|
| BA Spec | ✅ | docs/tasks/follow-up-reminder-ba-spec.md |
| Tech Design | ✅ | docs/design/follow-up-reminder-tech-design.md (Full / G nhiều hướng fix) |
| TL Review | ✅ | docs/reviews/design-review-follow-up-reminder.md (chỉ khi có action item; không thì ghi "inline") |
| API Spec | ⬜ | docs/api/follow-up-reminder-api-spec.md (khi needs_api_detail) |
| DB Migration | ⬜ | backend/src/main/resources/db/migration/… (khi needs_db_detail) |
| UX Spec | ⬜ | docs/design/follow-up-reminder-ux-spec.md (không bắt buộc) |
| Test cases | ✅ | docs/tests/follow-up-reminder-test-cases.md |

## Báo cáo (phiên con append cuối mỗi mốc: phase, việc xong, commit, test)

- 2026-11-30 dev xong (chưa commit). BE: V33 notification IN_APP + V34 mock; notification/{Notification, NotificationRepository, NotificationService, NotificationDtos, PatientNotificationController}; emr/{FollowUpQueryRepository (read-model, Q1b), FollowUpReminderService, FollowUpDtos, ReceptionFollowUpController}. Web: admin/followup/* + menu/route + RECEPTIONIST_PAGES; patient/{notifications.ts, components/NotificationBell.tsx + css}; landing prefill ngày qua router state (bookingPrefill.ts, LandingLayout, BookingWidget, BookingPickers.dateSelectable).
- Test: unit FollowUpReminderServiceTest 16 + NotificationServiceTest 5 đạt; FollowUpReminderIntegrationTest 4/4 đạt trên qa_follow_up_reminder (AC-03/08/09/10/19/20/26, migration); compile + `npm run typecheck` sạch. Chưa kiểm trên trình duyệt.
- Đã gắn <NotificationBell/> vào patient/layout/PatientLayout.tsx (2 hunk: import + right=, được phiên task cho phép). Prefill ngày chỉ áp khi ngày nằm trong dải 7 ngày của DateStrip.

- code-review (subagent code-reviewer, không biết design): LGTM, 0 Critical/Major; 4 nit không chặn (skipped ở chế độ filter không đếm người không TK, không chống gửi trùng đồng thời, dateSelectable dùng giờ máy, Page vs PagedModel). Đã gửi QA DUYỆT.
- qa-run: 64/64 xanh (5 lớp), typecheck sạch; chạy thật đạt AC-02/05/06/13–17/21/25(mô phỏng state)/27 + hồi quy. CHƯA kiểm UI: AC-01 (admin), AC-23/24/28 + huy hiệu chuông (không có TK bệnh nhân đăng nhập được có thông báo) — backend có IT. Lỗi có sẵn ngoài diff: WebBookingIntegrationTest#pendingLimitIsPerVisitDateNotAcrossDays sót dữ liệu SĐT 0977000555. Chấp nhận, đã drop DB qa. Bỏ distill (chưa có KB domain).
- Lưu ý commit: `web/src/features/patient/layout/PatientLayout.tsx` có hunk của cả task này (chuông) và patient-medical-profile — stage riêng hunk khi commit.

## Câu hỏi mở / Lệch spec (phiên con ghi vào đây VÀ báo điều phối — chưa giải quyết thì không đi tiếp)
- ba/design/tl-review (phiên task): spec 28 AC + 8 GĐ duyệt; design API /api/reception/follow-ups + /api/patient/notifications, mở rộng bảng notification (IN_APP, type/ref_id/payload/read_at); TL APPROVED kèm 8 action item. Đã mở session dev + QA.

### Q1 [spec-deviation] 2026-11-30 — RESOLVED (2026-11-30, phiên task)
V26 đã bỏ cột patient.relation, mỗi tài khoản tối đa 1 hồ sơ (uq_patient_owner). Design/AC-13/18/25 giả định hồ sơ người thân. Đề xuất: bỏ relation/ownerName khỏi read-model & payload; hồ sơ có owner_user_id = chính chủ tài khoản; prefill đặt lịch luôn là đặt cho mình (widget chính). Ngoài ra MedicalRecordRepository đang bị task patient-medical-profile sửa → đặt query read-model ở repository mới emr/repository/FollowUpQueryRepository thay vì sửa file đó.

**Trả lời (phiên task):** Chấp nhận (a)+(b): bỏ relation/ownerName, prefill luôn đặt cho mình; query ở FollowUpQueryRepository. Spec AC-13/18/25 + design đã sửa.

---

### full — Chat CSKH: khách (trang chủ, trang đặt lịch) chat với nhân viên, ô chat ở màn quản trị (`support-chat`)

**Phase**: `idle` ✅ ĐÓNG (2026-11-30).

**Thời gian**:

| Phase | Tổng | Chờ user | Làm việc |
|---|---|---|---|
| ba | 4p | 0p | 4p |
| design | 2p | 0p | 2p |
| tl-review | 0p | 0p | 0p |
| dev | 23p | 0p | 23p |
| code-review | 5p | 0p | 5p |
| qa-run | 44p | 0p | 44p |
| **Cộng** | 1g21 | 0p | 1g21 |

## Artifacts Registry (⬜ chưa có · ✅ đã có — tác giả artifact đổi khi ghi xong, điền đường dẫn)

| Artifact | Trạng thái | Đường dẫn |
|---|---|---|
| BA Spec | ✅ | docs/tasks/support-chat-ba-spec.md |
| Tech Design | ✅ | docs/design/support-chat-tech-design.md (Full / G nhiều hướng fix) |
| TL Review | ✅ | docs/reviews/design-review-support-chat.md (chỉ khi có action item; không thì ghi "inline") |
| API Spec | ⬜ | docs/api/support-chat-api-spec.md (khi needs_api_detail) |
| DB Migration | ⬜ | backend/src/main/resources/db/migration/… (khi needs_db_detail) |
| UX Spec | ⬜ | docs/design/support-chat-ux-spec.md (không bắt buộc) |
| Test cases | ⬜ | docs/tests/support-chat-test-cases.md |

## Báo cáo (phiên con append cuối mỗi mốc: phase, việc xong, commit, test)

## Câu hỏi mở / Lệch spec (phiên con ghi vào đây VÀ báo điều phối — chưa giải quyết thì không đi tiếp)

---

### c-nho — Style ô chat CSKH kiểu WhatsApp (`support-chat-style`)

**Phase**: `idle` ✅ ĐÓNG (2026-11-30).

**Thời gian**:

| Phase | Tổng | Chờ user | Làm việc |
|---|---|---|---|
| dev | 3p | 0p | 3p |
| **Cộng** | 3p | 0p | 3p |

## Artifacts Registry (⬜ chưa có · ✅ đã có — tác giả artifact đổi khi ghi xong, điền đường dẫn)

| Artifact | Trạng thái | Đường dẫn |
|---|---|---|
| BA Spec | ⬜ | docs/tasks/support-chat-style-ba-spec.md |
| Tech Design | ⬜ | docs/design/support-chat-style-tech-design.md (Full / G nhiều hướng fix) |
| TL Review | ⬜ | docs/reviews/design-review-support-chat-style.md (chỉ khi có action item; không thì ghi "inline") |
| API Spec | ⬜ | docs/api/support-chat-style-api-spec.md (khi needs_api_detail) |
| DB Migration | ⬜ | backend/src/main/resources/db/migration/… (khi needs_db_detail) |
| UX Spec | ⬜ | docs/design/support-chat-style-ux-spec.md (không bắt buộc) |
| Test cases | ⬜ | docs/tests/support-chat-style-test-cases.md |

## Báo cáo (phiên con append cuối mỗi mốc: phase, việc xong, commit, test)

## Câu hỏi mở / Lệch spec (phiên con ghi vào đây VÀ báo điều phối — chưa giải quyết thì không đi tiếp)

---

### B — Chạy Gemma 4 E4B local bằng Ollama trong Docker (`gemma-ollama`)

**Phase**: `idle` ✅ ĐÓNG (2026-12-02).

**Thời gian**:

| Phase | Tổng | Chờ user | Làm việc |
|---|---|---|---|
| dev | 23p | 0p | 23p |
| **Cộng** | 23p | 0p | 23p |

## Artifacts Registry (⬜ chưa có · ✅ đã có — tác giả artifact đổi khi ghi xong, điền đường dẫn)

| Artifact | Trạng thái | Đường dẫn |
|---|---|---|
| BA Spec | ⬜ | docs/tasks/gemma-ollama-ba-spec.md |
| Tech Design | ⬜ | docs/design/gemma-ollama-tech-design.md (Full / G nhiều hướng fix) |
| TL Review | ⬜ | docs/reviews/design-review-gemma-ollama.md (chỉ khi có action item; không thì ghi "inline") |
| API Spec | ⬜ | docs/api/gemma-ollama-api-spec.md (khi needs_api_detail) |
| DB Migration | ⬜ | backend/src/main/resources/db/migration/… (khi needs_db_detail) |
| UX Spec | ⬜ | docs/design/gemma-ollama-ux-spec.md (không bắt buộc) |
| Test cases | ⬜ | docs/tests/gemma-ollama-test-cases.md |

## Báo cáo (phiên con append cuối mỗi mốc: phase, việc xong, commit, test)

## Câu hỏi mở / Lệch spec (phiên con ghi vào đây VÀ báo điều phối — chưa giải quyết thì không đi tiếp)

---

### C — Nút chat với AI (Gemma) ở trang chủ (`ai-chat`)

**Phase**: `idle` ✅ ĐÓNG (2026-12-02).

**Thời gian**:

| Phase | Tổng | Chờ user | Làm việc |
|---|---|---|---|
| ba | 0p | 0p | 0p |
| dev | 8p | 0p | 8p |
| **Cộng** | 9p | 0p | 9p |

## Artifacts Registry (⬜ chưa có · ✅ đã có — tác giả artifact đổi khi ghi xong, điền đường dẫn)

| Artifact | Trạng thái | Đường dẫn |
|---|---|---|
| BA Spec | ✅ | docs/tasks/ai-chat-ba-spec.md |
| Tech Design | ⬜ | docs/design/ai-chat-tech-design.md (Full / G nhiều hướng fix) |
| TL Review | ✅ | inline trong docs/tasks/ai-chat-ba-spec.md |
| API Spec | ⬜ | docs/api/ai-chat-api-spec.md (khi needs_api_detail) |
| DB Migration | ⬜ | backend/src/main/resources/db/migration/… (khi needs_db_detail) |
| UX Spec | ⬜ | docs/design/ai-chat-ux-spec.md (không bắt buộc) |
| Test cases | ⬜ | docs/tests/ai-chat-test-cases.md |

## Báo cáo (phiên con append cuối mỗi mốc: phase, việc xong, commit, test)

## Câu hỏi mở / Lệch spec (phiên con ghi vào đây VÀ báo điều phối — chưa giải quyết thì không đi tiếp)

- dev+review+qa (Solo): BE `POST /api/public/ai/chat` + `AiChatServiceTest` 6/6 xanh; web `AiChatWidget` (feature support) + `useExclusivePanel`; typecheck sạch. Review subagent: 2 Major (NotNull, test rate limit) đã sửa. Chạy thật: Da liễu / Nhi / cấp cứu đúng, input null → 400, mở CSKH thì khung AI đóng, nút "Đặt lịch khám" cuộn tới form. ~10–15 giây/câu trên CPU.

---

### C-nho — Đưa thông tin phòng khám vào prompt trợ lý AI (`ai-clinic-info`)

**Phase**: `idle` ✅ ĐÓNG (2026-12-02).

**Thời gian**:

| Phase | Tổng | Chờ user | Làm việc |
|---|---|---|---|
| dev | 3p | 0p | 3p |
| **Cộng** | 3p | 0p | 3p |

## Artifacts Registry (⬜ chưa có · ✅ đã có — tác giả artifact đổi khi ghi xong, điền đường dẫn)

| Artifact | Trạng thái | Đường dẫn |
|---|---|---|
| BA Spec | ⬜ | docs/tasks/ai-clinic-info-ba-spec.md |
| Tech Design | ⬜ | docs/design/ai-clinic-info-tech-design.md (Full / G nhiều hướng fix) |
| TL Review | ⬜ | docs/reviews/design-review-ai-clinic-info.md (chỉ khi có action item; không thì ghi "inline") |
| API Spec | ⬜ | docs/api/ai-clinic-info-api-spec.md (khi needs_api_detail) |
| DB Migration | ⬜ | backend/src/main/resources/db/migration/… (khi needs_db_detail) |
| UX Spec | ⬜ | docs/design/ai-clinic-info-ux-spec.md (không bắt buộc) |
| Test cases | ⬜ | docs/tests/ai-clinic-info-test-cases.md |

## Báo cáo (phiên con append cuối mỗi mốc: phase, việc xong, commit, test)

## Câu hỏi mở / Lệch spec (phiên con ghi vào đây VÀ báo điều phối — chưa giải quyết thì không đi tiếp)

- dev+review+qa (Solo, C-nhỏ): `AiChatService` thêm khối "Thông tin phòng khám" (SiteContentService, WorkScheduleService.activeShifts, PriceListService.bySpecialty, ClinicCatalogService.publicDoctors) vào system prompt; test 8/8 xanh; review LGTM. Chạy thật: giá Tim mạch 150.000đ (khớp DB), giờ làm việc, bác sĩ khoa Mắt, địa chỉ đúng; hỏi dịch vụ không có → từ chối + mời gọi hotline. Câu mở: phí khám (CONSULT) trước đây chưa công khai qua /api/public — cần PO xác nhận được công khai.

---

### C-nho — Hướng dẫn triệu chứng cho trợ lý AI (`ai-symptom-guide`)

**Phase**: `idle` ✅ ĐÓNG (2026-12-02).

**Thời gian**:

| Phase | Tổng | Chờ user | Làm việc |
|---|---|---|---|
| dev | 34p | 0p | 34p |
| **Cộng** | 34p | 0p | 34p |

## Artifacts Registry (⬜ chưa có · ✅ đã có — tác giả artifact đổi khi ghi xong, điền đường dẫn)

| Artifact | Trạng thái | Đường dẫn |
|---|---|---|
| BA Spec | ⬜ | docs/tasks/ai-symptom-guide-ba-spec.md |
| Tech Design | ⬜ | docs/design/ai-symptom-guide-tech-design.md (Full / G nhiều hướng fix) |
| TL Review | ⬜ | docs/reviews/design-review-ai-symptom-guide.md (chỉ khi có action item; không thì ghi "inline") |
| API Spec | ⬜ | docs/api/ai-symptom-guide-api-spec.md (khi needs_api_detail) |
| DB Migration | ⬜ | backend/src/main/resources/db/migration/… (khi needs_db_detail) |
| UX Spec | ⬜ | docs/design/ai-symptom-guide-ux-spec.md (không bắt buộc) |
| Test cases | ⬜ | docs/tests/ai-symptom-guide-test-cases.md |

## Báo cáo (phiên con append cuối mỗi mốc: phase, việc xong, commit, test)

## Câu hỏi mở / Lệch spec (phiên con ghi vào đây VÀ báo điều phối — chưa giải quyết thì không đi tiếp)

- dev+qa (Solo, C-nhỏ): thêm `resources/ai/symptom-guide.md` + `AiChatService.symptomGuide` + prompt mới (lý do, mức khẩn, dấu hiệu cấp cứu, hỏi lại khi mơ hồ, emergency chỉ khi ĐANG nguy hiểm). Unit 10/10. Eval 22 câu: trước 19/22 (2 báo cấp cứu nhầm, "tôi bị mệt" đoán bừa) → 21/22 (còn 1 ca hỏi lại tuổi thay vì chọn Nội tổng quát — chấp nhận). Thời gian ~16 s/câu (trước ~12 s) do câu trả lời dài hơn.
- review vòng 1: REQUEST CHANGES (Major: trẻ < 3 tháng sốt đang xếp "khám hôm nay"). Đã sửa: thêm mức "Cấp cứu ngay" trong guide + prompt; từ khoá cứng mất thị lực đột ngột; bỏ 2 cụm Tim mạch trùng red flag. Unit 10/10. Eval 24 câu (thêm 2 ca cấp cứu): 24/24, ~15 s/câu. Nit để lại: so tên khoa chưa chuẩn hoá NFC, chưa test CRLF.

---

### D — Gộp Spring context dùng chung cho test tích hợp (CI too many clients) (`ci-shared-context`)

**Phase**: `idle` ✅ ĐÓNG (2026-12-02).

**Thời gian**:

| Phase | Tổng | Chờ user | Làm việc |
|---|---|---|---|
| tl-review | 0p | 0p | 0p |
| dev | 6p | 0p | 6p |
| **Cộng** | 7p | 0p | 7p |

## Artifacts Registry (⬜ chưa có · ✅ đã có — tác giả artifact đổi khi ghi xong, điền đường dẫn)

| Artifact | Trạng thái | Đường dẫn |
|---|---|---|
| BA Spec | ⬜ | docs/tasks/ci-shared-context-ba-spec.md |
| Tech Design | ⬜ | docs/design/ci-shared-context-tech-design.md (Full / G nhiều hướng fix) |
| TL Review | ⬜ | docs/reviews/design-review-ci-shared-context.md (chỉ khi có action item; không thì ghi "inline") |
| API Spec | ⬜ | docs/api/ci-shared-context-api-spec.md (khi needs_api_detail) |
| DB Migration | ⬜ | backend/src/main/resources/db/migration/… (khi needs_db_detail) |
| UX Spec | ⬜ | docs/design/ci-shared-context-ux-spec.md (không bắt buộc) |
| Test cases | ⬜ | docs/tests/ci-shared-context-test-cases.md |

## Báo cáo (phiên con append cuối mỗi mốc: phase, việc xong, commit, test)

## Câu hỏi mở / Lệch spec (phiên con ghi vào đây VÀ báo điều phối — chưa giải quyết thì không đi tiếp)

- tl-review (inline, APPROVED): Nguyên nhân CI "too many clients": 12 lớp *IntegrationTest mỗi lớp tự khai báo `@DynamicPropertySource qaDatabaseOnly` → key cache context khác nhau → 12 context × Hikari 10 = 120 > max_connections 100. Kế hoạch: lớp cha trừu tượng `vn.medischedule.QaIntegrationTest` giữ một bản `qaDatabaseOnly` (giữ nguyên guard DB qa_*); 12 lớp `extends` nó, xoá bản sao. Annotation `@SpringBootTest/@AutoConfigureMockMvc/properties/@MockBean` giữ ở lớp con → 8 lớp cấu hình giống nhau dùng chung 1 context; còn 4 context riêng (ClinicCatalog props, StaffDocument RANDOM_PORT+props, PatientArea @MockBean, SupportChatStream RANDOM_PORT+props) → 5 context ≈ 50 kết nối. Rủi ro: trạng thái bộ nhớ dùng chung — BookingRateLimiter đã được clear trong @BeforeEach, SupportChat dùng IP riêng mỗi ca. Không đổi code sản phẩm. Kiểm: chạy cả `*IntegrationTest` trên qa_ trước/sau.
- dev+qa: thêm `QaIntegrationTest`, 12 lớp extends (−167 dòng bản sao). Chạy cả `*IntegrationTest` trên qa_ci_shared_context: trước 53 lỗi too many clients (PatientArea 19, SupportChat 27, SupportChatStream 7) → sau 160/160 xanh, 0 dòng "too many clients"; các lớp nhỏ nhanh hơn (Appointment 10,6 s → 1,8 s).

---

### B — Xếp nút AI cạnh nút CSKH (`chat-fab-row`)

**Phase**: `idle` ✅ ĐÓNG (2026-12-02).

**Thời gian**:

| Phase | Tổng | Chờ user | Làm việc |
|---|---|---|---|
| dev | 0p | 0p | 0p |
| **Cộng** | 0p | 0p | 0p |

## Artifacts Registry (⬜ chưa có · ✅ đã có — tác giả artifact đổi khi ghi xong, điền đường dẫn)

| Artifact | Trạng thái | Đường dẫn |
|---|---|---|
| BA Spec | ⬜ | docs/tasks/chat-fab-row-ba-spec.md |
| Tech Design | ⬜ | docs/design/chat-fab-row-tech-design.md (Full / G nhiều hướng fix) |
| TL Review | ⬜ | docs/reviews/design-review-chat-fab-row.md (chỉ khi có action item; không thì ghi "inline") |
| API Spec | ⬜ | docs/api/chat-fab-row-api-spec.md (khi needs_api_detail) |
| DB Migration | ⬜ | backend/src/main/resources/db/migration/… (khi needs_db_detail) |
| UX Spec | ⬜ | docs/design/chat-fab-row-ux-spec.md (không bắt buộc) |
| Test cases | ⬜ | docs/tests/chat-fab-row-test-cases.md |

## Báo cáo (phiên con append cuối mỗi mốc: phase, việc xong, commit, test)

## Câu hỏi mở / Lệch spec (phiên con ghi vào đây VÀ báo điều phối — chưa giải quyết thì không đi tiếp)
- dev+qa (Solo, B): nút AI sang ngang bên trái nút CSKH (right 88px / mobile 70px), bỏ vị trí riêng của khung AI (mở cùng chỗ khung CSKH), Tooltip placement top. Typecheck sạch. Kiểm trên trình duyệt 1280×800 + 375×812: nút AI bấm được khi khung CSKH mở, bấm AI thì khung CSKH đóng, không cuộn ngang.

---

### B — Nút chat xếp dọc, khung chat mở bên trái (`chat-fab-column`)

**Phase**: `idle` ✅ ĐÓNG (2026-12-02).

**Thời gian**:

| Phase | Tổng | Chờ user | Làm việc |
|---|---|---|---|
| dev | 0p | 0p | 0p |
| **Cộng** | 0p | 0p | 0p |

## Artifacts Registry (⬜ chưa có · ✅ đã có — tác giả artifact đổi khi ghi xong, điền đường dẫn)

| Artifact | Trạng thái | Đường dẫn |
|---|---|---|
| BA Spec | ⬜ | docs/tasks/chat-fab-column-ba-spec.md |
| Tech Design | ⬜ | docs/design/chat-fab-column-tech-design.md (Full / G nhiều hướng fix) |
| TL Review | ⬜ | docs/reviews/design-review-chat-fab-column.md (chỉ khi có action item; không thì ghi "inline") |
| API Spec | ⬜ | docs/api/chat-fab-column-api-spec.md (khi needs_api_detail) |
| DB Migration | ⬜ | backend/src/main/resources/db/migration/… (khi needs_db_detail) |
| UX Spec | ⬜ | docs/design/chat-fab-column-ux-spec.md (không bắt buộc) |
| Test cases | ⬜ | docs/tests/chat-fab-column-test-cases.md |

## Báo cáo (phiên con append cuối mỗi mốc: phase, việc xong, commit, test)

## Câu hỏi mở / Lệch spec (phiên con ghi vào đây VÀ báo điều phối — chưa giải quyết thì không đi tiếp)
- dev+qa (Solo, B): đổi lại theo yêu cầu: 2 nút xếp dọc (AI trên CSKH: bottom 88px / mobile 70px), khung chat (.sc-panel) mở bên trái cột nút, đáy ngang nút dưới cùng (right 88px bottom 20px; mobile left 8 right 70 bottom 12). Typecheck sạch. Kiểm 1280×800 + 375×812: khung cách cột nút 12px, cả hai nút bấm được khi khung mở, chuyển khung loại trừ nhau, không cuộn ngang.

---

### C — Trợ lý AI hiện chữ dần (streaming) (`ai-chat-stream`)

**Phase**: `idle` ✅ ĐÓNG (2026-12-02).

**Thời gian**:

| Phase | Tổng | Chờ user | Làm việc |
|---|---|---|---|
| ba | 0p | 0p | 0p |
| dev | 18p | 0p | 18p |
| **Cộng** | 18p | 0p | 18p |

## Artifacts Registry (⬜ chưa có · ✅ đã có — tác giả artifact đổi khi ghi xong, điền đường dẫn)

| Artifact | Trạng thái | Đường dẫn |
|---|---|---|
| BA Spec | ⬜ | docs/tasks/ai-chat-stream-ba-spec.md |
| Tech Design | ⬜ | docs/design/ai-chat-stream-tech-design.md (Full / G nhiều hướng fix) |
| TL Review | ⬜ | docs/reviews/design-review-ai-chat-stream.md (chỉ khi có action item; không thì ghi "inline") |
| API Spec | ⬜ | docs/api/ai-chat-stream-api-spec.md (khi needs_api_detail) |
| DB Migration | ⬜ | backend/src/main/resources/db/migration/… (khi needs_db_detail) |
| UX Spec | ⬜ | docs/design/ai-chat-stream-ux-spec.md (không bắt buộc) |
| Test cases | ⬜ | docs/tests/ai-chat-stream-test-cases.md |

## Báo cáo (phiên con append cuối mỗi mốc: phase, việc xong, commit, test)

## Câu hỏi mở / Lệch spec (phiên con ghi vào đây VÀ báo điều phối — chưa giải quyết thì không đi tiếp)
- tl-review inline APPROVED: thiết kế ở docs/tasks/ai-chat-ba-spec.md § Thiết kế streaming; không đổi schema/quyền; endpoint public mới dùng chung rate limit 20/10 phút/IP.
- dev+qa+review (Solo): prompt văn xuôi + thẻ [[KHOA; CAP_CUU]], POST /api/public/ai/chat/stream (SseEmitter, virtual thread), sse.ts tách readEventStream, AiChatWidget hiện chữ dần. Unit 11/11; ai_eval 24/24 qua /chat; stream thật chữ đầu ~0,8 s; UI: chữ dần ~1 s → 15 s rồi 'Gợi ý: Nhi'. Review LGTM (nit: chưa abort khi đóng khung, chưa test stream() bằng server giả). Đã sửa: prompt 'chữ thường' khiến model viết không hoa → đổi câu chữ.

---

### C-nho — Hướng dẫn da liễu chi tiết cho trợ lý AI (`ai-derm-guide`)

**Phase**: `idle` ✅ ĐÓNG (2026-12-02).

**Thời gian**:

| Phase | Tổng | Chờ user | Làm việc |
|---|---|---|---|
| dev | 29p | 0p | 29p |
| **Cộng** | 29p | 0p | 29p |

## Artifacts Registry (⬜ chưa có · ✅ đã có — tác giả artifact đổi khi ghi xong, điền đường dẫn)

| Artifact | Trạng thái | Đường dẫn |
|---|---|---|
| BA Spec | ⬜ | docs/tasks/ai-derm-guide-ba-spec.md |
| Tech Design | ⬜ | docs/design/ai-derm-guide-tech-design.md (Full / G nhiều hướng fix) |
| TL Review | ⬜ | docs/reviews/design-review-ai-derm-guide.md (chỉ khi có action item; không thì ghi "inline") |
| API Spec | ⬜ | docs/api/ai-derm-guide-api-spec.md (khi needs_api_detail) |
| DB Migration | ⬜ | backend/src/main/resources/db/migration/… (khi needs_db_detail) |
| UX Spec | ⬜ | docs/design/ai-derm-guide-ux-spec.md (không bắt buộc) |
| Test cases | ⬜ | docs/tests/ai-derm-guide-test-cases.md |

## Báo cáo (phiên con append cuối mỗi mốc: phase, việc xong, commit, test)

## Câu hỏi mở / Lệch spec (phiên con ghi vào đây VÀ báo điều phối — chưa giải quyết thì không đi tiếp)
- dev+qa (Solo, C-nhỏ): thêm mục 'Da liễu chi tiết' vào symptom-guide.md + 10 câu da liễu vào scripts/ai_eval.py (34 câu). Mốc trước 32/34 (sai: bong tróc da sau thuốc không báo cấp cứu; ngứa + vàng da → Da liễu). Sau 33/34: cả 2 ca đúng; câu sai duy nhất là lỗi 503 hạ tầng (Ollama trả Content-Type octet-stream ở câu đầu sau khởi động) — đã sửa trong task ai-derm-image (đọc body dạng chuỗi). Unit 13/13.

---

### C — Trợ lý AI xem ảnh da liễu (không lưu ảnh) (`ai-derm-image`)

**Phase**: `idle` ✅ ĐÓNG (2026-12-02).

**Thời gian**:

| Phase | Tổng | Chờ user | Làm việc |
|---|---|---|---|
| ba | 1p | 0p | 1p |
| dev | 28p | 0p | 28p |
| **Cộng** | 30p | 0p | 30p |

## Artifacts Registry (⬜ chưa có · ✅ đã có — tác giả artifact đổi khi ghi xong, điền đường dẫn)

| Artifact | Trạng thái | Đường dẫn |
|---|---|---|
| BA Spec | ⬜ | docs/tasks/ai-derm-image-ba-spec.md |
| Tech Design | ⬜ | docs/design/ai-derm-image-tech-design.md (Full / G nhiều hướng fix) |
| TL Review | ⬜ | docs/reviews/design-review-ai-derm-image.md (chỉ khi có action item; không thì ghi "inline") |
| API Spec | ⬜ | docs/api/ai-derm-image-api-spec.md (khi needs_api_detail) |
| DB Migration | ⬜ | backend/src/main/resources/db/migration/… (khi needs_db_detail) |
| UX Spec | ⬜ | docs/design/ai-derm-image-ux-spec.md (không bắt buộc) |
| Test cases | ⬜ | docs/tests/ai-derm-image-test-cases.md |

## Báo cáo (phiên con append cuối mỗi mốc: phase, việc xong, commit, test)

## Câu hỏi mở / Lệch spec (phiên con ghi vào đây VÀ báo điều phối — chưa giải quyết thì không đi tiếp)
- tl-review inline APPROVED: thiết kế § Thiết kế ảnh da liễu trong docs/tasks/ai-chat-ba-spec.md; không schema mới, không lưu ảnh; dùng chung rate limit.
- dev+qa+review (Solo): ảnh da liễu trong khung AI (đồng ý 1 lần, thu nhỏ 768 px, không lưu), backend imageDataUrl (≤1,5 MB, magic bytes), content nhiều phần gửi Ollama, prompt Nhiệm vụ 3; read timeout 90→180 s, stream 240 s (câu đầu có ảnh sau khởi động ~60 s, trước 503). Đo: ảnh ≤512 px model không nhận → giữ 768. Unit 13/13; API + UI chạy thật đạt. Review LGTM; đã làm 2 nit (nền trắng PNG, rate limit trước decode). Kèm yêu cầu UI trong lúc làm: nút rung + vòng viền mỗi 2 s (không box-shadow), nút AI viền 3 px + icon xanh, icon 2 nút đậm hơn.

---

### C-nho — Câu trả lời ảnh da liễu tốt hơn (`ai-derm-image-answer`)

**Phase**: `idle` ✅ ĐÓNG (2026-12-02).

**Thời gian**:

| Phase | Tổng | Chờ user | Làm việc |
|---|---|---|---|
| dev | 51p | 0p | 51p |
| **Cộng** | 51p | 0p | 51p |

## Artifacts Registry (⬜ chưa có · ✅ đã có — tác giả artifact đổi khi ghi xong, điền đường dẫn)

| Artifact | Trạng thái | Đường dẫn |
|---|---|---|
| BA Spec | ⬜ | docs/tasks/ai-derm-image-answer-ba-spec.md |
| Tech Design | ⬜ | docs/design/ai-derm-image-answer-tech-design.md (Full / G nhiều hướng fix) |
| TL Review | ⬜ | docs/reviews/design-review-ai-derm-image-answer.md (chỉ khi có action item; không thì ghi "inline") |
| API Spec | ⬜ | docs/api/ai-derm-image-answer-api-spec.md (khi needs_api_detail) |
| DB Migration | ⬜ | backend/src/main/resources/db/migration/… (khi needs_db_detail) |
| UX Spec | ⬜ | docs/design/ai-derm-image-answer-ux-spec.md (không bắt buộc) |
| Test cases | ⬜ | docs/tests/ai-derm-image-answer-test-cases.md |

## Báo cáo (phiên con append cuối mỗi mốc: phase, việc xong, commit, test)

## Câu hỏi mở / Lệch spec (phiên con ghi vào đây VÀ báo điều phối — chưa giải quyết thì không đi tiếp)
- dev+qa+review (Solo, C-nhỏ): image-guide.md (khung 5 phần, câu mẫu ca nhẹ, thuật ngữ, bảng hình ảnh→khả năng, zona khám hôm nay/mai) chỉ ghép khi có ảnh (prompt có ảnh ~3.700 token → tách để câu chữ gọn); OLLAMA_CONTEXT_LENGTH 8192 (RAM 4,4/7,6 GB); làm nóng khi khởi động (135 s nền, câu đầu sau đó 16 s thay vì 503); thẻ thiếu → suy khoa nếu câu trả lời nhắc đúng 1 khoa; red flag bong da diện rộng. Unit 14/14. Ảnh thật: từ 'xin lỗi... nốt đỏ' → mô tả dát đỏ + sẩn, nêu viêm da tiếp xúc / trứng cá đỏ / mụn viêm, hỏi thêm, dặn chăm sóc, mức khẩn; ảnh vòng tròn → nấm da. Bộ 34 câu chữ: 33/34 (câu sai bong da sau thuốc — đã thêm từ khoá, kiểm lại → cấp cứu). Còn hạn chế: model vẫn hỏi lại 'bao lâu' khi khách đã nói. Review: 1 Major (mức khẩn zona) đã sửa + nit.

---

### C-nho — Đồng bộ dữ liệu tiếp đón, triệu chứng và sửa lỗi thông báo đặt hộ (`reception-sync-and-fixes`)

**Phase**: `idle` ✅ ĐÓNG (2026-12-06).

Đồng bộ designationFee/symptoms/bookedByUserId từ doctor_request, thêm triệu chứng đặt hộ & vãng lai, sửa toast Invalid Date, đổi nhãn Hủy khám

**Thời gian**:

| Phase | Tổng | Chờ user | Làm việc |
|---|---|---|---|
| dev | 5p | 0p | 5p |
| code-review | 11p | 0p | 11p |
| qa-run | 5p | 0p | 5p |
| **Cộng** | 23p | 0p | 23p |

## Artifacts Registry (⬜ chưa có · ✅ đã có — tác giả artifact đổi khi ghi xong, điền đường dẫn)

| Artifact | Trạng thái | Đường dẫn |
|---|---|---|
| BA Spec | ⬜ | docs/tasks/reception-sync-and-fixes-ba-spec.md |
| Tech Design | ⬜ | docs/design/reception-sync-and-fixes-tech-design.md (Full / G nhiều hướng fix) |
| TL Review | ⬜ | docs/reviews/design-review-reception-sync-and-fixes.md (chỉ khi có action item; không thì ghi "inline") |
| API Spec | ⬜ | docs/api/reception-sync-and-fixes-api-spec.md (khi needs_api_detail) |
| DB Migration | ⬜ | backend/alembic/versions/… (khi needs_db_detail) |
| UX Spec | ⬜ | docs/design/reception-sync-and-fixes-ux-spec.md (không bắt buộc) |
| Test cases | ⬜ | docs/tests/reception-sync-and-fixes-test-cases.md |

## Báo cáo (phiên con append cuối mỗi mốc: phase, việc xong, commit, test)

- dev+review+qa (Solo, C-nhỏ):
  - Backend: sửa `AppointmentService.createFromDoctorRequest` gán `designationFee` theo khoa bác sĩ (`PriceListService.designationFee`), chép `symptoms` và `bookedByUserId` từ `DoctorRequest`; thêm nhận/lưu `symptoms` (tối đa 500 ký tự) khi nhân viên đặt hộ (`StaffBookingRequest`), tiếp nhận vãng lai (`WalkInRequest`) và trả `symptoms` trong `QueueItem` (`findQueueRows`).
  - Frontend: thêm ô nhập triệu chứng ở `BookingCreateDialog` và `WalkInDialog`; hiển thị triệu chứng ở `BookingPage`, `TodayCheckInTab`, `ClinicQueueTab`; sửa lỗi toast `Invalid Date` khi đặt lịch hộ không chọn bác sĩ (`startAt == null`); đồng nhất nhãn `"Xin về"` thành `"Hủy khám"` trên 3 màn.
  - Review độc lập (subagent `code-reviewer`): LGTM (0 Critical/Major), đã áp 2 Nit (bỏ ctor dư `QueueItem`, thêm `.booking-symptoms` giới hạn độ rộng cột & đồng nhất tiêu đề Modal hủy lượt khám).
  - QA: `npm --prefix web run typecheck` sạch; 6 lớp JUnit Unit + Integration (`ReceptionDeskServiceTest`, `DoctorRequestServiceTest`, `AppointmentServiceTest`, `ReceptionDeskIntegrationTest`, `AppointmentIntegrationTest`, `DoctorRequestIntegrationTest`) xanh 100% trên `qa_reception_sync_and_fixes` (đã drop DB tạm); chạy thật Backend `:8085` + Frontend `:5175` + kiểm thử API/Chrome đạt.

## Câu hỏi mở / Lệch spec (phiên con ghi vào đây VÀ báo điều phối — chưa giải quyết thì không đi tiếp)

---

### C — Lễ tân đổi lịch hẹn hộ khách (`reception-reschedule`)

**Phase**: `idle` ✅ ĐÓNG (2026-12-06).

Lễ tân đổi lịch hẹn hộ khách: API reschedule + BookingRescheduleDialog ở Lịch hẹn và Tiếp đón

**Thời gian**:

| Phase | Tổng | Chờ user | Làm việc |
|---|---|---|---|
| ba | 0p | 0p | 0p |
| dev | 7p | 0p | 7p |
| code-review | 4p | 0p | 4p |
| qa-run | 33p | 0p | 33p |
| **Cộng** | 45p | 0p | 45p |

## Artifacts Registry (⬜ chưa có · ✅ đã có — tác giả artifact đổi khi ghi xong, điền đường dẫn)

| Artifact | Trạng thái | Đường dẫn |
|---|---|---|
| BA Spec | ⬜ | docs/tasks/reception-reschedule-ba-spec.md |
| Tech Design | ⬜ | docs/design/reception-reschedule-tech-design.md (Full / G nhiều hướng fix) |
| TL Review | ⬜ | docs/reviews/design-review-reception-reschedule.md (chỉ khi có action item; không thì ghi "inline") |
| API Spec | ⬜ | docs/api/reception-reschedule-api-spec.md (khi needs_api_detail) |
| DB Migration | ⬜ | backend/alembic/versions/… (khi needs_db_detail) |
| UX Spec | ⬜ | docs/design/reception-reschedule-ux-spec.md (không bắt buộc) |
| Test cases | ⬜ | docs/tests/reception-reschedule-test-cases.md |

## Báo cáo (phiên con append cuối mỗi mốc: phase, việc xong, commit, test)

- dev+review+qa (Solo, Flow C): spec `docs/tasks/modify-reception-reschedule.md` (TL inline). BE `POST /api/reception/appointments/{id}/reschedule` (`rescheduleByStaff`, không chặn mốc 2h/trần 2 lần, giữ trần 2 cho DB CHECK; `assignSchedule` bỏ qua kiểm ca đầy khi đổi giờ trong chính ca). FE `BookingRescheduleDialog` + nút Đổi lịch ở `/admin/bookings` và Tab Tiếp đón. Review vòng 1: 1 Major (option bác sĩ không trực + nút xác nhận) đã sửa; vòng 2 LGTM. QA: typecheck sạch; 6 lớp Unit + Integration xanh trên `qa_reception_reschedule` (đã drop).

## Câu hỏi mở / Lệch spec (phiên con ghi vào đây VÀ báo điều phối — chưa giải quyết thì không đi tiếp)

---

### C — Thông báo in-app cho bệnh nhân khi Lễ tân xử lý lịch hẹn và yêu cầu bác sĩ (`reception-notifications`)

**Phase**: `idle` ✅ ĐÓNG (2026-12-07).

Thông báo In-App cho bệnh nhân khi Lễ tân xử lý lịch hẹn và yêu cầu bác sĩ (V40 + 5 loại Notification + NotificationBell)

**Thời gian**:

| Phase | Tổng | Chờ user | Làm việc |
|---|---|---|---|
| ba | 0p | 0p | 0p |
| dev | 8p | 0p | 8p |
| code-review | 6p | 0p | 6p |
| qa-run | 1p | 0p | 1p |
| **Cộng** | 16p | 0p | 16p |

## Artifacts Registry (⬜ chưa có · ✅ đã có — tác giả artifact đổi khi ghi xong, điền đường dẫn)

| Artifact | Trạng thái | Đường dẫn |
|---|---|---|
| BA Spec | ⬜ | docs/tasks/reception-notifications-ba-spec.md |
| Tech Design | ⬜ | docs/design/reception-notifications-tech-design.md (Full / G nhiều hướng fix) |
| TL Review | ⬜ | docs/reviews/design-review-reception-notifications.md (chỉ khi có action item; không thì ghi "inline") |
| API Spec | ⬜ | docs/api/reception-notifications-api-spec.md (khi needs_api_detail) |
| DB Migration | ⬜ | backend/alembic/versions/… (khi needs_db_detail) |
| UX Spec | ⬜ | docs/design/reception-notifications-ux-spec.md (không bắt buộc) |
| Test cases | ⬜ | docs/tests/reception-notifications-test-cases.md |

## Báo cáo (phiên con append cuối mỗi mốc: phase, việc xong, commit, test)

- dev+review+qa (Solo, Flow C): spec `docs/tasks/modify-reception-notifications.md` (TL inline). Migration `V40__notification_reception_types.sql` nới cột `notification.type` (`VARCHAR(30)`) và `ck_notification_type` thêm 5 loại thông báo Lễ tân. BE `PatientService.ownerUserIdOf`, `AppointmentService` (`cancel`, `rescheduleByStaff`, `reassignDoctor`) và `DoctorRequestService` (`scheduleByStaff`, `rejectByStaff`) gửi `IN_APP` cho chủ hồ sơ & người đặt (khử trùng bằng `LinkedHashSet`). FE `NotificationBell.tsx` thêm nút `Xem lịch hẹn` / `Đặt lịch mới`. Review vòng 1: 2 Major trong test mới + 3 Nit đã sửa; vòng 2 LGTM. QA: `npm --prefix web run typecheck` sạch; 7 lớp Unit + Integration (`ReceptionDeskServiceTest`, `DoctorRequestServiceTest`, `NotificationServiceTest`, `AppointmentServiceTest`, `ReceptionDeskIntegrationTest`, `AppointmentIntegrationTest`, `FollowUpReminderIntegrationTest`) xanh 100% trên `qa_reception_notifications` (đã drop).

## Câu hỏi mở / Lệch spec (phiên con ghi vào đây VÀ báo điều phối — chưa giải quyết thì không đi tiếp)

---

### C — Menu Ho so benh nhan cho Le tan, In phieu STT tiep don va tu lam moi hang doi (`reception-patient-lookup-and-print`)

**Phase**: `idle` ✅ ĐÓNG (2026-12-07).

Hoan thanh menu Ho so benh nhan (/admin/reception-patients), API tim kiem/tao/lich su benh nhan, in phieu STT tiep don va tu dong lam moi hang doi 15s.

**Thời gian**:

| Phase | Tổng | Chờ user | Làm việc |
|---|---|---|---|
| ba | 0p | 0p | 0p |
| dev | 4p | 0p | 4p |
| code-review | 7p | 0p | 7p |
| qa-run | 2p | 0p | 2p |
| **Cộng** | 14p | 0p | 14p |

## Artifacts Registry (⬜ chưa có · ✅ đã có — tác giả artifact đổi khi ghi xong, điền đường dẫn)

| Artifact | Trạng thái | Đường dẫn |
|---|---|---|
| BA Spec | ⬜ | docs/tasks/reception-patient-lookup-and-print-ba-spec.md |
| Tech Design | ⬜ | docs/design/reception-patient-lookup-and-print-tech-design.md (Full / G nhiều hướng fix) |
| TL Review | ⬜ | docs/reviews/design-review-reception-patient-lookup-and-print.md (chỉ khi có action item; không thì ghi "inline") |
| API Spec | ⬜ | docs/api/reception-patient-lookup-and-print-api-spec.md (khi needs_api_detail) |
| DB Migration | ⬜ | backend/alembic/versions/… (khi needs_db_detail) |
| UX Spec | ⬜ | docs/design/reception-patient-lookup-and-print-ux-spec.md (không bắt buộc) |
| Test cases | ⬜ | docs/tests/reception-patient-lookup-and-print-test-cases.md |

## Báo cáo (phiên con append cuối mỗi mốc: phase, việc xong, commit, test)

## Câu hỏi mở / Lệch spec (phiên con ghi vào đây VÀ báo điều phối — chưa giải quyết thì không đi tiếp)

---

### C-nho — Trợ lý AI: thông báo lỗi theo nguyên nhân, base-url theo OLLAMA_PORT (`ai-chat-errors`)

**Phase**: `idle` ✅ ĐÓNG (2026-12-08).

**Thời gian**:

| Phase | Tổng | Chờ user | Làm việc |
|---|---|---|---|
| dev | 4p | 0p | 4p |
| **Cộng** | 4p | 0p | 4p |

## Artifacts Registry (⬜ chưa có · ✅ đã có — tác giả artifact đổi khi ghi xong, điền đường dẫn)

| Artifact | Trạng thái | Đường dẫn |
|---|---|---|
| BA Spec | ⬜ | docs/tasks/ai-chat-errors-ba-spec.md |
| Tech Design | ⬜ | docs/design/ai-chat-errors-tech-design.md (Full / G nhiều hướng fix) |
| TL Review | ⬜ | docs/reviews/design-review-ai-chat-errors.md (chỉ khi có action item; không thì ghi "inline") |
| API Spec | ⬜ | docs/api/ai-chat-errors-api-spec.md (khi needs_api_detail) |
| DB Migration | ⬜ | backend/src/main/resources/db/migration/… (khi needs_db_detail) |
| UX Spec | ⬜ | docs/design/ai-chat-errors-ux-spec.md (không bắt buộc) |
| Test cases | ⬜ | docs/tests/ai-chat-errors-test-cases.md |

## Báo cáo (phiên con append cuối mỗi mốc: phase, việc xong, commit, test)

## Câu hỏi mở / Lệch spec (phiên con ghi vào đây VÀ báo điều phối — chưa giải quyết thì không đi tiếp)

---

### C — Dashboard chinh sua / doi STT thu cong cho Le tan (`reception-queue-reorder`)

**Phase**: `idle` ✅ ĐÓNG (2026-12-08).

Them tab Dieu phoi STT cho Le tan (KPI dashboard, Len/Xuong/Uu tien/Doi STT Insert-Shift), V41 QUEUE_REORDERED, /api/notifications va chuong thong bao Bac si. 32/32 JUnit pass, typecheck sach.

**Thời gian**:

| Phase | Tổng | Chờ user | Làm việc |
|---|---|---|---|
| ba | 16p | 0p | 16p |
| tl-review | 0p | 0p | 0p |
| dev | 4p | 0p | 4p |
| qa-run | 6p | 0p | 6p |
| **Cộng** | 27p | 0p | 27p |

## Artifacts Registry (⬜ chưa có · ✅ đã có — tác giả artifact đổi khi ghi xong, điền đường dẫn)

| Artifact | Trạng thái | Đường dẫn |
|---|---|---|
| BA Spec | ✅ | docs/tasks/reception-queue-reorder-ba-spec.md |
| Tech Design | ⬜ | docs/design/reception-queue-reorder-tech-design.md (Full / G nhiều hướng fix) |
| TL Review | ⬜ | docs/reviews/design-review-reception-queue-reorder.md (chỉ khi có action item; không thì ghi "inline") |
| API Spec | ⬜ | docs/api/reception-queue-reorder-api-spec.md (khi needs_api_detail) |
| DB Migration | ⬜ | backend/alembic/versions/… (khi needs_db_detail) |
| UX Spec | ⬜ | docs/design/reception-queue-reorder-ux-spec.md (không bắt buộc) |
| Test cases | ⬜ | docs/tests/reception-queue-reorder-test-cases.md |

## Báo cáo (phiên con append cuối mỗi mốc: phase, việc xong, commit, test)

## Câu hỏi mở / Lệch spec (phiên con ghi vào đây VÀ báo điều phối — chưa giải quyết thì không đi tiếp)

---

### Full — Khu Bác sĩ Lô 1: Hàng đợi (D3), Khám bệnh (D1), Kê đơn (D2), Tra cứu EMR (D5) (`doctor-core`)

**Phase**: `idle` ✅ ĐÓNG (2026-12-09).

Hoàn tất Lô 1 khu Bác sĩ (D3 Hàng đợi + SSE màn hình gọi số, D1 Khám bệnh & CLS & CarePlan, D2 Kê đơn điện tử & duyệt thay thế thuốc, D5 Tra cứu & trích sao EMR); 87/87 test tự động + live browser QA PASSED

**Thời gian**:

| Phase | Tổng | Chờ user | Làm việc |
|---|---|---|---|
| ba | 5p | 0p | 5p |
| design | 12p | 0p | 12p |
| tl-review | 0p | 0p | 0p |
| dev | 57p | 0p | 57p |
| code-review | 5g20 | 0p | 5g20 |
| qa-plan | 2p | 0p | 2p |
| qa-run | 28p | 0p | 28p |
| **Cộng** | 7g06 | 0p | 7g06 |

## Artifacts Registry (⬜ chưa có · ✅ đã có — tác giả artifact đổi khi ghi xong, điền đường dẫn)

| Artifact | Trạng thái | Đường dẫn |
|---|---|---|
| BA Spec | ⬜ | docs/tasks/doctor-core-ba-spec.md |
| Tech Design | ⬜ | docs/design/doctor-core-tech-design.md (Full / G nhiều hướng fix) |
| TL Review | ⬜ | docs/reviews/design-review-doctor-core.md (chỉ khi có action item; không thì ghi "inline") |
| API Spec | ⬜ | docs/api/doctor-core-api-spec.md (khi needs_api_detail) |
| DB Migration | ⬜ | backend/alembic/versions/… (khi needs_db_detail) |
| UX Spec | ⬜ | docs/design/doctor-core-ux-spec.md (không bắt buộc) |
| Test cases | ⬜ | docs/tests/doctor-core-test-cases.md |

## Báo cáo (phiên con append cuối mỗi mốc: phase, việc xong, commit, test)

## Câu hỏi mở / Lệch spec (phiên con ghi vào đây VÀ báo điều phối — chưa giải quyết thì không đi tiếp)

---

### C — Trợ lý AI: bác sĩ trực, gợi ý bác sĩ, đặt lịch qua chat (`ai-doctor-booking`)

**Phase**: `idle` ✅ ĐÓNG (2026-12-14).

Trợ lý AI trang chủ tra lịch trực 7 ngày, đề xuất bác sĩ + ca gần nhất (ưu tiên bác sĩ từng khám cho bệnh nhân), đặt lịch qua thẻ xác nhận dùng API form trang chủ; server chốt câu đặt lịch, cache prompt (13–58 s/câu), hiện theo câu + chia đoạn. QA: ai_eval 34/34, 109 unit/IT xanh; chấp nhận Minor B-18 và giới hạn tra sẵn ngày/ca. Seed phân ca V44.

**Thời gian**:

| Phase | Tổng | Chờ user | Làm việc |
|---|---|---|---|
| ba | 8p | 0p | 8p |
| tl-review | 1p | 0p | 1p |
| dev | 18p | 0p | 18p |
| code-review | 7p | 0p | 7p |
| qa-run | 24g03 | 0p | 24g03 |
| **Cộng** | 24g39 | 0p | 24g39 |

## Artifacts Registry (⬜ chưa có · ✅ đã có — tác giả artifact đổi khi ghi xong, điền đường dẫn)

| Artifact | Trạng thái | Đường dẫn |
|---|---|---|
| BA Spec | ✅ | docs/tasks/ai-doctor-booking-ba-spec.md |
| Tech Design | ⬜ | docs/design/ai-doctor-booking-tech-design.md (Full / G nhiều hướng fix) |
| TL Review | ✅ | docs/reviews/design-review-ai-doctor-booking.md (chỉ khi có action item; không thì ghi "inline") |
| API Spec | ⬜ | docs/api/ai-doctor-booking-api-spec.md (khi needs_api_detail) |
| DB Migration | ⬜ | backend/src/main/resources/db/migration/… (khi needs_db_detail) |
| UX Spec | ⬜ | docs/design/ai-doctor-booking-ux-spec.md (không bắt buộc) |
| Test cases | ⬜ | docs/tests/ai-doctor-booking-test-cases.md |

## Báo cáo (phiên con append cuối mỗi mốc: phase, việc xong, commit, test)
- vòng cuối 2 (chưa commit): sửa câu "không có bác sĩ trực" sai khi model ghi ô bác sĩ "A hoặc B" → đặt theo khoa. Test 109/109, typecheck sạch.
- vòng cuối (chưa commit): B-19 (câu note mới), khớp tên bác sĩ nguyên từ, ts./ths. trong claimsBooked. Test 106/106, typecheck sạch.
- qa-run vòng 3 (chưa commit): B-13..B-17. Test 104/104, typecheck sạch. Model thật (chat() mới + Ollama, dữ liệu DB dev, giờ giả 14/12 10:00): B-13 không còn báo đã đặt, nói đúng sáng mai không có bác sĩ CXK; B-15, B-14 đúng; B-16 có thẻ 3/3. Nguyên nhân B-16: model ghi ô bác sĩ "Không chỉ định" → server coi là tên bác sĩ; thiếu ô SĐT cũng bị loại. B-17 (ảnh) chưa đo.
- qa-run vòng 2 (chưa commit): B-11, B-12, B-07, B-08. Test 100/100 (gồm AiChatIntegrationTest trên qa_ai_doctor_booking), typecheck sạch. B-11: trước = mỗi câu cached 0, đọc lại ~4.300 token (~100–140 s); nguyên nhân = dòng "Bây giờ HH:mm" đầu khối lịch đổi mỗi phút (đo: đổi 1 phút → cached 0, 79 s; y hệt → cached 4120, 0,4 s). Sau (gọi thẳng Ollama, cùng bố cục code mới): cached 4205, sinh trọn câu 38,4 / 13,4 / 26,4 s. Còn đọc lại cả prompt (~115 s) khi: sau khởi động (warm-up), ca kết thúc, admin sửa lịch/giá, sang ngày.
- qa-run: sửa B-01..B-10 (chưa commit). Unit 89/89, typecheck sạch; prompt ảnh + 10 tin = 5.683 token (dữ liệu dựng theo 9 bác sĩ). CHƯA chạy lại trên model thật / ai_eval; backend :8085 cần khởi động lại mới nạp bản sửa.
- code-review: theo yêu cầu phiên task, thêm `V43__seed_doctor_work_assignments.sql` (mock phân ca 14 ngày, ngoài phạm vi ban đầu). Đã chạy thử trong BEGIN/ROLLBACK trên DB dev (171 dòng, 9 bác sĩ); CHƯA áp qua Flyway, chưa chạy test tích hợp.
- dev xong (chưa commit). Test unit 73/73 (AiChatService 21, WorkSchedule 12, PatientAppointment 14, Appointment 26); `npm run typecheck` sạch. CHƯA: đo token thật (AI1), `scripts/ai_eval.py`, chạy thật UI/endpoint — Docker không khởi động được. Khác design: PastDoctor kèm tên/khoa; "Triệu chứng" trên thẻ điền từ câu hỏi của khách (sửa được); lịch > 2.500 ký tự thì prompt chỉ ghi 3 ngày.

## Câu hỏi mở / Lệch spec (phiên con ghi vào đây VÀ báo điều phối — chưa giải quyết thì không đi tiếp)

---

### C-nho — Trang Trợ lý y tế cho bệnh nhân (`patient-assistant-page`)

**Phase**: `idle` ✅ ĐÓNG (2026-12-15).

**Thời gian**:

| Phase | Tổng | Chờ user | Làm việc |
|---|---|---|---|
| dev | 40p | 0p | 40p |
| **Cộng** | 40p | 0p | 40p |

## Artifacts Registry (⬜ chưa có · ✅ đã có — tác giả artifact đổi khi ghi xong, điền đường dẫn)

| Artifact | Trạng thái | Đường dẫn |
|---|---|---|
| BA Spec | ⬜ | docs/tasks/patient-assistant-page-ba-spec.md |
| Tech Design | ⬜ | docs/design/patient-assistant-page-tech-design.md (Full / G nhiều hướng fix) |
| TL Review | ⬜ | docs/reviews/design-review-patient-assistant-page.md (chỉ khi có action item; không thì ghi "inline") |
| API Spec | ⬜ | docs/api/patient-assistant-page-api-spec.md (khi needs_api_detail) |
| DB Migration | ⬜ | backend/src/main/resources/db/migration/… (khi needs_db_detail) |
| UX Spec | ⬜ | docs/design/patient-assistant-page-ux-spec.md (không bắt buộc) |
| Test cases | ⬜ | docs/tests/patient-assistant-page-test-cases.md |

## Báo cáo (phiên con append cuối mỗi mốc: phase, việc xong, commit, test)

## Câu hỏi mở / Lệch spec (phiên con ghi vào đây VÀ báo điều phối — chưa giải quyết thì không đi tiếp)

## Delta (C-nhỏ, user duyệt 2026-12-15)

- Bệnh nhân đăng nhập: `/` chuyển sang `/me/assistant` (giữ hash + state), trang "Trợ lý y tế" = chat AI toàn trang (kiểu Gemini/ChatGPT). Bỏ trang chủ đặt lịch cho bệnh nhân.
- Thanh điều hướng khu bệnh nhân: "Đặt lịch khám" → "Trợ lý y tế".
- Nút nổi AI → nút Đặt lịch: mở popup BookingWidget (booker = tài khoản). `#dat-lich` và prefill từ thông báo tái khám mở popup này (BOOKING_PATH cũ vẫn chạy).
- Nút chat CSKH giữ nguyên (đặt ở PatientLayout nên có ở mọi trang /me/*).
- Khách vãng lai: trang chủ + widget AI không đổi. Không đổi API / schema / quyền.

---

### C-nho — Tăng tốc trả lời trợ lý AI (warm-up, max_tokens, num_thread) (`ai-speedup`)

**Phase**: `idle` ✅ ĐÓNG (2026-12-15).

**Thời gian**:

| Phase | Tổng | Chờ user | Làm việc |
|---|---|---|---|
| dev | 1g28 | 0p | 1g28 |
| **Cộng** | 1g28 | 0p | 1g28 |

## Artifacts Registry (⬜ chưa có · ✅ đã có — tác giả artifact đổi khi ghi xong, điền đường dẫn)

| Artifact | Trạng thái | Đường dẫn |
|---|---|---|
| BA Spec | ⬜ | docs/tasks/ai-speedup-ba-spec.md |
| Tech Design | ⬜ | docs/design/ai-speedup-tech-design.md (Full / G nhiều hướng fix) |
| TL Review | ⬜ | docs/reviews/design-review-ai-speedup.md (chỉ khi có action item; không thì ghi "inline") |
| API Spec | ⬜ | docs/api/ai-speedup-api-spec.md (khi needs_api_detail) |
| DB Migration | ⬜ | backend/src/main/resources/db/migration/… (khi needs_db_detail) |
| UX Spec | ⬜ | docs/design/ai-speedup-ux-spec.md (không bắt buộc) |
| Test cases | ⬜ | docs/tests/ai-speedup-test-cases.md |

## Báo cáo (phiên con append cuối mỗi mốc: phase, việc xong, commit, test)

## Câu hỏi mở / Lệch spec (phiên con ghi vào đây VÀ báo điều phối — chưa giải quyết thì không đi tiếp)

## Delta (C-nhỏ, user duyệt mục 1, 2, 4 rồi 3 — 2026-12-15)

Đo trên máy (i7-13700H, 16 GB, Ollama Docker CPU, VM Docker 7,5 GB, swap 1,3 GB):
- Prompt 4.655 token; đọc ~38-53 tok/s → mất cache = ~2 phút; nạp model sau khi Docker khởi động lại 136 s.
- Khi nóng: cache dùng lại ~4.470 token, chỉ đọc 120-330 token (5-15 s); sinh chữ 135 token TB @ 5,6 tok/s ≈ 24 s → phần chính.
- Tốc độ sinh không phụ thuộc độ dài prompt (647 tok: 5,8; 3.047 tok: 5,2 tok/s).
- ai_eval bản cũ: 34/34, 1062 s (31 s/câu).

Làm:
1. Làm nóng định kỳ 2 phút (`keepWarm`): prompt đổi hoặc Ollama không giữ model (GET /api/ps) thì gửi lại system prompt; virtual thread, read timeout 10 phút, log số token prompt.
2. `max_tokens` 400 + dặn "tối đa 5 câu ngắn".
3. Lịch trực trong prompt luôn 3 ngày (`PROMPT_DAYS`), ngày 4-7 dựa vào lookup(); tra lịch / đề xuất vẫn 7 ngày.
4. num_thread: đo 6/8/12/14 luồng — mặc định đã tốt nhất (12-14 luồng chậm gấp 3) → không đổi.
