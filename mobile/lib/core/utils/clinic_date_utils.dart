/// Tiện ích định dạng ngày, giờ và tiền tệ theo múi giờ phòng khám (`Asia/Ho_Chi_Minh`, `UTC+7`).
abstract final class ClinicDateUtils {
  static const List<String> _weekdaysVi = <String>[
    'Thứ 2',
    'Thứ 3',
    'Thứ 4',
    'Thứ 5',
    'Thứ 6',
    'Thứ 7',
    'Chủ nhật',
  ];

  /// Thời gian hiện tại quy về giờ phòng khám (`UTC+7`) để tránh lệch ngày nếu thiết bị đặt UTC.
  static DateTime nowInClinic() {
    return DateTime.now().toUtc().add(const Duration(hours: 7));
  }

  /// Trả về chuỗi `YYYY-MM-DD`.
  static String toIsoDate(DateTime date) {
    final y = date.year.toString().padLeft(4, '0');
    final m = date.month.toString().padLeft(2, '0');
    final d = date.day.toString().padLeft(2, '0');
    return '$y-$m-$d';
  }

  /// Chuỗi ngày hôm nay theo giờ phòng khám (`YYYY-MM-DD`).
  static String todayIso() => toIsoDate(nowInClinic());

  /// Kiểm tra `YYYY-MM-DD` có phải hôm nay theo giờ phòng khám hay không.
  static bool isToday(String? isoDate) {
    if (isoDate == null || isoDate.isEmpty) return false;
    return isoDate.trim() == todayIso();
  }

  /// Phân tích `YYYY-MM-DD` sang `DateTime` cục bộ (chỉ ngày).
  static DateTime? tryParseIsoDate(String? isoDate) {
    if (isoDate == null || isoDate.length < 10) return null;
    final parts = isoDate.substring(0, 10).split('-');
    if (parts.length != 3) return null;
    final y = int.tryParse(parts[0]);
    final m = int.tryParse(parts[1]);
    final d = int.tryParse(parts[2]);
    if (y == null || m == null || d == null) return null;
    return DateTime(y, m, d);
  }

  /// Định dạng `YYYY-MM-DD` -> `DD/MM/YYYY`.
  static String formatDmy(String? isoDate) {
    final dt = tryParseIsoDate(isoDate);
    if (dt == null) return isoDate ?? '';
    final d = dt.day.toString().padLeft(2, '0');
    final m = dt.month.toString().padLeft(2, '0');
    return '$d/$m/${dt.year}';
  }

  /// Nhãn thứ tiếng Việt từ `DateTime` (`Thứ 2`..`Chủ nhật`).
  static String weekdayLabel(DateTime date) {
    return _weekdaysVi[(date.weekday - 1).clamp(0, 6)];
  }

  /// Nhãn thứ ngắn gọn cho ô chọn ngày ngang (`T2`..`T7`, `CN`).
  static String shortWeekday(DateTime date) {
    if (date.weekday == DateTime.sunday) return 'CN';
    return 'T${date.weekday + 1}';
  }

  /// Định dạng đầy đủ `Thứ ..., DD/MM/YYYY` từ `YYYY-MM-DD`.
  static String formatFullDate(String? isoDate) {
    final dt = tryParseIsoDate(isoDate);
    if (dt == null) return isoDate ?? '';
    return '${weekdayLabel(dt)}, ${formatDmy(isoDate)}';
  }

  /// Trích xuất trực tiếp `HH:mm` từ `HH:mm:ss` hoặc chuỗi ISO `YYYY-MM-DDTHH:mm:ss+07:00`
  /// của phòng khám mà không đổi theo múi giờ máy khách (khớp `BookingWidget.tsx`).
  static String? extractHhMm(String? raw) {
    if (raw == null || raw.trim().isEmpty) return null;
    final value = raw.trim();
    final tIndex = value.indexOf('T');
    if (tIndex >= 0 && value.length >= tIndex + 6) {
      return value.substring(tIndex + 1, tIndex + 6);
    }
    if (value.length >= 5 && value[2] == ':') {
      return value.substring(0, 5);
    }
    return value;
  }

  /// Ghép mốc thời gian khám theo giờ phòng khám (`+07:00`) để tính lịch nhắc trước `24h` và `2h`.
  static DateTime? resolveAppointmentDateTimeUtc({
    required String visitDate,
    String? startAt,
    String? workShiftStart,
  }) {
    if (startAt != null && startAt.trim().isNotEmpty) {
      final parsed = DateTime.tryParse(startAt.trim());
      if (parsed != null) return parsed.toUtc();
    }
    final date = tryParseIsoDate(visitDate);
    if (date == null) return null;
    final hhmm = extractHhMm(workShiftStart) ?? '07:30';
    final parts = hhmm.split(':');
    final hour = parts.isNotEmpty ? (int.tryParse(parts[0]) ?? 7) : 7;
    final minute = parts.length > 1 ? (int.tryParse(parts[1]) ?? 30) : 30;
    // Giờ phòng khám là UTC+7 => trừ 7 tiếng để ra UTC chuẩn
    return DateTime.utc(date.year, date.month, date.day, hour, minute)
        .subtract(const Duration(hours: 7));
  }

  /// Định dạng tiền tệ Việt Nam (`150.000 đ`).
  static String formatVnd(num amount) {
    final rounded = amount.round();
    final isNegative = rounded < 0;
    final digits = rounded.abs().toString();
    final buffer = StringBuffer();
    for (var i = 0; i < digits.length; i++) {
      if (i > 0 && (digits.length - i) % 3 == 0) {
        buffer.write('.');
      }
      buffer.write(digits[i]);
    }
    return '${isNegative ? '-' : ''}${buffer.toString()} đ';
  }
}
