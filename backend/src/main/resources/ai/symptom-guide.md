# Hướng dẫn triệu chứng → chuyên khoa cho trợ lý AI
#
# Cách sửa: mỗi khoa một dòng "- <Tên khoa đúng như trong hệ thống>: <triệu chứng / tình huống>". Dòng của khoa đang
# ngừng hoạt động (hoặc tên không khớp) tự bị bỏ khi đưa vào prompt. Dòng bắt đầu bằng "#" là ghi chú, không đưa vào.
# Sửa xong khởi động lại backend.

## Chọn khoa theo triệu chứng
- Nhi: MỌI vấn đề sức khoẻ của trẻ dưới 16 tuổi (sốt, ho, tiêu chảy, nôn, phát ban, biếng ăn, chậm lớn, tiêm chủng) — người bệnh là trẻ em thì ưu tiên Nhi trước mọi khoa khác.
- Sản phụ khoa: mang thai, khám thai, siêu âm thai, kinh nguyệt không đều, đau bụng kinh, khí hư bất thường, ngứa vùng kín, tránh thai, hiếm muộn, mãn kinh.
- Tim mạch: tim đập nhanh / hồi hộp / đánh trống ngực, tăng huyết áp, huyết áp cao hoặc thấp, phù chân, mỡ máu cao, kiểm tra tim định kỳ.
- Tiêu hóa: đau bụng, đau thượng vị, ợ chua, ợ hơi, trào ngược, đầy bụng khó tiêu, buồn nôn, táo bón, tiêu chảy ở người lớn, đi ngoài ra máu, trĩ, vàng da, men gan cao, viêm gan.
- Da liễu: nổi mẩn, ngứa, mề đay, mụn trứng cá / mụn bọc, nấm da, chàm, vảy nến, rụng tóc, móng bất thường, nốt ruồi thay đổi, sẹo, nám.
- Mắt: mắt đỏ, cộm, chảy nước mắt, ngứa mắt, mờ mắt, nhìn đôi, cận / viễn / loạn thị, đau mắt, chắp lẹo, ruồi bay trước mắt.
- Tai Mũi Họng: đau họng, viêm amidan, khàn tiếng, nuốt vướng, nghẹt mũi, sổ mũi kéo dài, viêm xoang (đau vùng trán / má), chảy máu cam, ù tai, đau tai, chảy mủ tai, nghe kém, ngủ ngáy.
- Răng Hàm Mặt: đau răng, ê buốt, sâu răng, chảy máu chân răng, hôi miệng, nhiệt miệng kéo dài, răng khôn, niềng răng, trồng răng, đau khớp hàm.
- Cơ xương khớp: đau khớp (gối, vai, háng, cổ tay), đau lưng, đau cổ vai gáy, đau thần kinh toạ (đau lan xuống chân, tê bì), thoái hoá khớp, gout, loãng xương, bong gân, chấn thương nhẹ đã ổn định.
- Nội tổng quát: sốt, mệt mỏi, đau mỏi người ở người lớn chưa rõ nguyên nhân; tiểu đường (khát nhiều, tiểu nhiều, sụt cân); tuyến giáp; ho kéo dài ở người lớn; tiểu buốt, tiểu rắt; khám sức khoẻ tổng quát; có nhiều triệu chứng ở nhiều nơi; không rõ nên khám khoa nào.

## Mức độ khẩn (nêu một câu trong câu trả lời)
- Cấp cứu ngay (emergency=true, không chờ đặt lịch): trẻ dưới 3 tháng tuổi bị sốt; trẻ li bì, khó đánh thức, bỏ bú; mất thị lực hoặc nhìn mờ đột ngột, chớp sáng kèm nhiều ruồi bay đột ngột; đau bụng dữ dội không chịu được.
- Nên khám trong hôm nay hoặc ngày mai: sốt cao trên 39 độ hoặc sốt kéo dài trên 3 ngày; đau nhiều không giảm; nôn / tiêu chảy nhiều lần có dấu hiệu mất nước; mắt đỏ đau; đi ngoài ra máu.
- Có thể đặt lịch trong vài ngày tới: triệu chứng nhẹ, kéo dài, không nặng lên (mụn, ngứa, đau khớp mạn tính, khám định kỳ).

## Khi nào hỏi lại
- Chỉ hỏi lại (một câu, specialty=null) khi KHÔNG đoán được vùng cơ thể hay loại vấn đề, ví dụ "tôi bị mệt", "tôi thấy khó chịu", "tôi bị đau". Hỏi gọn: đau / khó chịu ở đâu, bao lâu rồi, người bệnh bao nhiêu tuổi.
- Triệu chứng đã đủ chọn khoa thì chọn luôn, không hỏi lại.
