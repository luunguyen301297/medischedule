"""
Xuất dữ liệu hiện có trong DB dev ra file seed Flyway để người khác fetch code về có cùng dữ liệu.

    python scripts/export_seed.py

- Đọc nội dung trang chủ (site_content) từ container Postgres của docker compose
- Ghi lại backend/src/main/resources/db/seed/R__seed_dev_data.sql (phần nội dung trang chủ + tài khoản demo)
- Không xuất tài khoản thật (email, mã băm mật khẩu cá nhân): chỉ tạo tài khoản demo theo từng vai trò

Flyway chạy lại file R__ mỗi khi nội dung file đổi, nhưng nội dung trang chủ chỉ được ghi đè ở máy
chưa từng sửa trang chủ trong /admin (site_content.updated_by trống). Máy đã sửa giữ nguyên nội dung của mình.
"""
import json
import pathlib
import subprocess
import sys

ROOT = pathlib.Path(__file__).resolve().parent.parent
SEED = ROOT / "backend/src/main/resources/db/seed/R__seed_dev_data.sql"

# Tài khoản demo: (email, username, họ tên, vai trò). Mật khẩu chung DEMO_PASSWORD, băm bằng pgcrypto lúc nạp.
DEMO_PASSWORD = "demo@123"
DEMO_USERS = [
    ("bacsi.demo@medischedule.local", "bacsi", "BS. Trần Minh Khoa", "DOCTOR"),
    ("letan.demo@medischedule.local", "letan", "Nguyễn Thu Hà", "RECEPTIONIST"),
    ("duocsi.demo@medischedule.local", "duocsi", "DS. Lê Quang Huy", "PHARMACIST"),
    ("benhnhan.demo@medischedule.local", "benhnhan", "Phạm Ngọc Anh", "PATIENT"),
]

# (chuyên khoa, phòng khám mẫu)
DEMO_ROOMS = [
    ("Nội tổng quát", "P101"), ("Nhi", "P102"), ("Tai Mũi Họng", "P103"), ("Da liễu", "P104"),
    ("Sản phụ khoa", "P105"), ("Tim mạch", "P106"), ("Tiêu hóa", "P107"), ("Cơ xương khớp", "P108"),
    ("Mắt", "P109"), ("Răng Hàm Mặt", "P110"),
]


def psql(sql: str) -> str:
    cmd = ["docker", "compose", "exec", "-T", "postgres", "sh", "-c",
           'psql -U "$POSTGRES_USER" -d "$POSTGRES_DB" -tA -c "$0"', sql]
    return subprocess.run(cmd, cwd=ROOT, check=True, capture_output=True).stdout.decode("utf-8").strip()


def q(s: str) -> str:
    """Chuỗi SQL an toàn (nhân đôi dấu nháy đơn)."""
    return "'" + s.replace("'", "''") + "'"


def build(homepage: dict) -> str:
    content = json.dumps(homepage, ensure_ascii=False, indent=2)
    users = ",\n".join(
        f"    ({q(e)}, {q(u)}, {q(n)}, {q(r)})" for e, u, n, r in DEMO_USERS
    )
    rooms = ",\n".join(f"    ({q(s)}, {q(r)})" for s, r in DEMO_ROOMS)
    return f"""-- ============================================================================
-- Dữ liệu dev dùng chung (Flyway repeatable migration). SINH TỰ ĐỘNG bởi scripts/export_seed.py
-- Sửa nội dung trang chủ ở /admin/homepage rồi chạy lại script để cập nhật file này.
--
-- Chạy sau các migration V*, và chạy lại mỗi khi file này thay đổi.
-- Không ghi đè dữ liệu người dùng đã sửa: trang chủ chỉ cập nhật khi chưa sửa ở /admin, tài khoản demo chỉ thêm khi chưa có.
-- Chỉ nạp khi FLYWAY_LOCATIONS có classpath:db/seed (mặc định ở môi trường dev, xem application.yml).
-- ============================================================================

CREATE EXTENSION IF NOT EXISTS pgcrypto;

-- 1. Nội dung trang chủ (đặt lịch đầu trang, giới thiệu chung, các cụm ảnh nền)
INSERT INTO site_content (content_key, content, updated_at)
VALUES ('homepage', {q(content)}::jsonb, now())
ON CONFLICT (content_key) DO UPDATE SET content = EXCLUDED.content, updated_at = now()
-- Chỉ ghi đè nội dung chưa từng được sửa ở /admin/homepage (updated_by trống = do migration/seed tạo).
-- Máy đã sửa trang chủ giữ nguyên; muốn lấy bản seed mới nhất thì xóa dữ liệu: docker compose down -v
WHERE site_content.updated_by IS NULL;

-- 2. Tài khoản demo cho từng vai trò, mật khẩu: {DEMO_PASSWORD}
--    (tài khoản quản trị admin / admin@123 do backend tự tạo lúc khởi động, xem AdminInitializer)
INSERT INTO users (email, username, password_hash, full_name, role_id)
SELECT v.email, v.username, crypt({q(DEMO_PASSWORD)}, gen_salt('bf', 10)), v.full_name, r.id
FROM (VALUES
{users}
) AS v(email, username, full_name, role_code)
JOIN roles r ON r.code = v.role_code
ON CONFLICT DO NOTHING;   -- trùng email hoặc username thì bỏ qua

-- 3. Mỗi chuyên khoa (seed ở V8) một phòng khám mẫu; chuyên khoa đã đổi tên/xóa thì bỏ qua, phòng đã có thì giữ nguyên
INSERT INTO room (name, specialty_id)
SELECT v.room, s.id
FROM (VALUES
{rooms}
) AS v(specialty, room)
JOIN specialty s ON s.name = v.specialty AND s.active   -- chuyên khoa đang ngừng không được có phòng hoạt động
ON CONFLICT DO NOTHING;

-- 4. Danh mục và lô thuốc demo cho màn Dược sĩ (idempotent)
INSERT INTO drug (name, active_ingredient, unit, sale_price, min_stock, active)
SELECT v.name, v.active_ingredient, v.unit, v.sale_price, v.min_stock, TRUE
FROM (VALUES
    ('Paracetamol 500mg', 'Paracetamol', 'viên', 1500::NUMERIC(12), 50),
    ('Amoxicillin 500mg', 'Amoxicillin', 'viên', 3500::NUMERIC(12), 30),
    ('Vitamin C 1000mg', 'Ascorbic acid', 'viên', 2200::NUMERIC(12), 40),
    ('Omeprazole 20mg', 'Omeprazole', 'viên', 2800::NUMERIC(12), 25)
) AS v(name, active_ingredient, unit, sale_price, min_stock)
WHERE NOT EXISTS (SELECT 1 FROM drug d WHERE d.name = v.name);

INSERT INTO drug_batch (drug_id, batch_no, expiry_date, quantity, import_price, supplier)
SELECT d.id, v.batch_no, v.expiry_date, v.quantity, v.import_price, v.supplier
FROM (VALUES
    ('Paracetamol 500mg', 'PARA-2027-01', DATE '2027-06-30', 120, 900::NUMERIC(12), 'Công ty Dược Hà Nội'),
    ('Amoxicillin 500mg', 'AMOX-2027-02', DATE '2027-08-31', 80, 2400::NUMERIC(12), 'Công ty Dược Central'),
    ('Vitamin C 1000mg', 'VITC-2027-03', DATE '2027-10-31', 100, 1400::NUMERIC(12), 'Công ty Dược Sài Gòn'),
    ('Omeprazole 20mg', 'OME-2027-04', DATE '2027-12-31', 60, 1800::NUMERIC(12), 'Công ty Dược Việt Đức')
) AS v(name, batch_no, expiry_date, quantity, import_price, supplier)
JOIN drug d ON d.name = v.name
WHERE NOT EXISTS (
    SELECT 1 FROM drug_batch b WHERE b.drug_id = d.id AND b.batch_no = v.batch_no
);

-- 5. Hồ sơ staff mặc định cho các tài khoản nhân sự demo (bacsi / letan / duocsi) nếu chưa có
INSERT INTO staff (user_id, full_name, specialty_id, degree, accepts_designation, active)
SELECT u.id,
       u.full_name,
       CASE
           WHEN r.code = 'DOCTOR'
               THEN (SELECT s.id FROM specialty s WHERE s.active ORDER BY s.id LIMIT 1)
           ELSE NULL
       END,
       CASE WHEN r.code = 'DOCTOR' THEN 'BS.CKI' ELSE NULL END,
       (r.code = 'DOCTOR'),
       TRUE
FROM users u
JOIN roles r ON r.id = u.role_id
WHERE u.username IN ('bacsi', 'letan', 'duocsi')
ON CONFLICT (user_id) DO NOTHING;
"""


def main() -> None:
    raw = psql("select content::text from site_content where content_key = 'homepage'")
    if not raw:
        sys.exit("Không có dòng site_content 'homepage' trong DB")
    homepage = json.loads(raw)
    SEED.parent.mkdir(parents=True, exist_ok=True)
    SEED.write_text(build(homepage), encoding="utf-8", newline="\n")
    print(f"Đã ghi {SEED.relative_to(ROOT)}: {len(homepage.get('sections', []))} cụm ảnh nền, {len(DEMO_USERS)} tài khoản demo")


if __name__ == "__main__":
    main()
