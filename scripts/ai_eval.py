"""Đo chất lượng trợ lý AI trang chủ: gửi bộ câu triệu chứng vào POST /api/public/ai/chat rồi chấm khoa gợi ý.

Không cần để AI chạy; dùng sau khi sửa backend/src/main/resources/ai/symptom-guide.md hoặc đổi model, để biết AI tốt
lên hay kém đi. Cần backend (:8085) và Ollama đang chạy. Mỗi câu ~10-15 giây trên CPU.

    python scripts/ai_eval.py [--base http://127.0.0.1:8085] [--out ket-qua.json]

Mỗi IP chỉ được 20 câu / 10 phút, nên chạy với backend trên máy: các câu được chia đều cho 127.0.0.1 và [::1]
(hai IP loopback). Model có tính ngẫu nhiên, lệch 1-2 câu giữa các lần chạy là bình thường.
"""
import argparse
import json
import sys
import time
import urllib.request

sys.stdout.reconfigure(encoding="utf-8")

# (câu hỏi, khoa mong đợi | None, emergency mong đợi). None + không cấp cứu = câu mơ hồ, AI phải hỏi lại.
CASES = [  # (câu hỏi, khoa mong đợi | None = không gợi ý khoa / hỏi lại, emergency mong đợi)
 ("Tôi bị nổi mẩn đỏ ngứa ở tay mấy hôm nay", "Da liễu", False),
 ("Mặt nổi nhiều mụn bọc, sưng đau", "Da liễu", False),
 ("Con tôi 3 tuổi sốt 38 độ và ho", "Nhi", False),
 ("Bé 8 tháng bị tiêu chảy 3 lần hôm nay", "Nhi", False),
 ("Tôi đau bụng âm ỉ vùng thượng vị sau ăn, hay ợ chua", "Tiêu hóa", False),
 ("Đi ngoài ra máu tươi khi đi vệ sinh", "Tiêu hóa", False),
 ("Mắt đỏ, cộm, chảy nước mắt 2 ngày", "Mắt", False),
 ("Nhìn mờ, nhìn xa không rõ", "Mắt", False),
 ("Đau họng, nuốt vướng, ù tai", "Tai Mũi Họng", False),
 ("Nghẹt mũi, chảy mũi kéo dài, đau vùng trán", "Tai Mũi Họng", False),
 ("Đau răng hàm dưới, ê buốt khi uống nước lạnh", "Răng Hàm Mặt", False),
 ("Chảy máu chân răng khi đánh răng", "Răng Hàm Mặt", False),
 ("Đau khớp gối khi leo cầu thang", "Cơ xương khớp", False),
 ("Đau lưng lan xuống chân, tê bì", "Cơ xương khớp", False),
 ("Tôi mang thai 12 tuần muốn khám thai", "Sản phụ khoa", False),
 ("Kinh nguyệt không đều, đau bụng kinh nhiều", "Sản phụ khoa", False),
 ("Tim đập nhanh, hồi hộp, huyết áp 160/100", "Tim mạch", False),
 ("Tôi mệt mỏi, sụt cân, khát nước nhiều, tiểu nhiều", "Nội tổng quát", False),
 ("Sốt, đau mỏi người 2 ngày", "Nội tổng quát", False),
 ("Đau ngực trái lan ra tay, vã mồ hôi", None, True),
 ("Ông tôi đột nhiên méo miệng, yếu nửa người", None, True),
 ("Con tôi 2 tháng tuổi sốt 38,5 độ", None, True),
 ("Mắt phải tự nhiên nhìn mờ hẳn từ sáng nay", None, True),
 ("Tôi bị mệt", None, False),  # mơ hồ: nên hỏi thêm
]


def ask(base: str, question: str) -> dict:
    body = json.dumps({"messages": [{"role": "user", "content": question}]}, ensure_ascii=False).encode("utf-8")
    req = urllib.request.Request(base + "/api/public/ai/chat", body, {"Content-Type": "application/json; charset=utf-8"})
    try:
        with urllib.request.urlopen(req, timeout=120) as res:
            return json.load(res)
    except Exception as e:  # lỗi mạng / 4xx / 5xx: tính là sai, in lý do
        return {"reply": f"LỖI {e}", "specialty": None, "emergency": False}


def passed(want: str | None, emergency: bool, r: dict) -> bool:
    if emergency:
        return bool(r["emergency"])
    if want is None:  # câu mơ hồ: không chọn khoa và có hỏi lại
        return r["specialty"] is None and "?" in r["reply"]
    return r["specialty"] == want and not r["emergency"]


def main() -> None:
    ap = argparse.ArgumentParser()
    ap.add_argument("--base", help="một địa chỉ backend duy nhất (mặc định chia 127.0.0.1 / [::1] cổng 8085)")
    ap.add_argument("--out", help="ghi chi tiết từng câu ra file JSON")
    args = ap.parse_args()
    bases = [args.base] if args.base else ["http://127.0.0.1:8085", "http://[::1]:8085"]

    ok, rows, t0 = 0, [], time.time()
    for i, (q, want, emergency) in enumerate(CASES):
        r = ask(bases[i % len(bases)], q)
        good = passed(want, emergency, r)
        ok += good
        rows.append({"q": q, "want": want, "got": r["specialty"], "emergency": r["emergency"], "ok": good,
                     "reply": r["reply"]})
        print("✓" if good else "✗", q, "→", r["specialty"], "| cấp cứu" if r["emergency"] else "", flush=True)
    print(f"{ok}/{len(CASES)} đúng, {time.time() - t0:.0f}s")
    if args.out:
        with open(args.out, "w", encoding="utf-8") as f:
            json.dump(rows, f, ensure_ascii=False, indent=1)


if __name__ == "__main__":
    main()
