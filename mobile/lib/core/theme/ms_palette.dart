import 'package:flutter/material.dart';

/// Bảng màu nguồn duy nhất của ứng dụng di động MediSchedule.
/// Ánh xạ 1-1 từ `web/src/shared/theme/theme.ts`:
/// - Chủ đạo duy nhất: Cyan y tế (`#0E7490`)
/// - Nền phẳng trắng (`#FFFFFF`), phân tách bằng viền (`#D5E7EC`), không đổ bóng.
abstract final class MsPalette {
  static const Color primary = Color(0xFF0E7490);
  static const Color primaryHover = Color(0xFF155E75);
  static const Color primaryActive = Color(0xFF164E63);
  static const Color primarySoft = Color(0xFFECFEFF);
  static const Color primaryTint = Color(0xFFE9F6F9);

  static const Color brand = Color(0xFF0E7490);
  static const Color brandInk = Color(0xFFE0F7FA);

  static const Color onPrimary = Color(0xFFFFFFFF);
  static const Color onPrimaryLine = Color(0x3DFFFFFF);

  static const Color success = Color(0xFF059669);
  static const Color successSoft = Color(0xFFECFDF5);
  static const Color warning = Color(0xFFD97706);
  static const Color warningSoft = Color(0xFFFFFBEB);
  static const Color error = Color(0xFFDC2626);
  static const Color errorSoft = Color(0xFFFEF2F2);

  static const Color ink = Color(0xFF0F2A33);
  static const Color inkSoft = Color(0xFF3D5A64);
  static const Color border = Color(0xFFD5E7EC);
  static const Color surface = Color(0xFFFFFFFF);

  static const Color chatWall = Color(0xFFE7F2F4);
  static const Color chatMine = Color(0xFFCDEEF4);
  static const Color chatDot = Color(0xFFD3E6EA);

  static const Color skeletonBase = Color(0xFFE9F6F9);
  static const Color skeletonHighlight = Color(0xFFF4FAFC);
}
