import 'package:flutter/material.dart';

/// Logo MediSchedule vẽ chính xác theo ảnh mẫu:
/// - Tờ lịch bo góc lồng nhẹ phía sau cánh phải của dấu cộng y tế
/// - Dấu cộng bo góc mềm viền xanh cổ vịt đậm `#0B5D70`, ở tâm có chiếc lá thảo dược uốn chéo mềm mại.
class MediScheduleLogoMark extends StatelessWidget {
  const MediScheduleLogoMark({super.key, this.size = 78});

  final double size;

  @override
  Widget build(BuildContext context) {
    return RepaintBoundary(
      child: CustomPaint(
        size: Size.square(size),
        painter: const _MediScheduleLogoPainter(),
      ),
    );
  }
}

class _MediScheduleLogoPainter extends CustomPainter {
  const _MediScheduleLogoPainter();

  @override
  void paint(Canvas canvas, Size size) {
    final sx = size.width / 88.0;
    final sy = size.height / 72.0;
    final s = sx < sy ? sx : sy;
    canvas.save();
    canvas.translate((size.width - 88.0 * s) / 2, (size.height - 72.0 * s) / 2);
    canvas.scale(s);

    const tealDark = Color(0xFF0B5C6E);
    const tealMid = Color(0xFF14859D);
    const tealLeaf = Color(0xFF1994AD);

    // 1. Tờ lịch phía sau (bên phải)
    final calRect = RRect.fromRectAndRadius(
      const Rect.fromLTWH(41, 13, 37, 41),
      const Radius.circular(8),
    );
    canvas.drawRRect(
      calRect,
      Paint()..color = const Color(0xFFE7F5F7),
    );

    // Phần đầu tờ lịch tô đậm như ảnh mẫu
    canvas.save();
    canvas.clipRRect(calRect);
    canvas.drawRect(
      const Rect.fromLTWH(41, 13, 37, 11),
      Paint()..color = tealDark,
    );
    canvas.restore();

    // Khung viền tờ lịch
    canvas.drawRRect(
      calRect,
      Paint()
        ..color = tealDark
        ..style = PaintingStyle.stroke
        ..strokeWidth = 3.4,
    );

    // 2 tai móc treo lịch trên đỉnh (có viền sáng tách nhẹ khỏi thanh đầu lịch)
    for (final x in const <double>[51.5, 67.5]) {
      final hookRRect = RRect.fromRectAndRadius(
        Rect.fromCenter(center: Offset(x, 12.5), width: 5.2, height: 10.5),
        const Radius.circular(2.6),
      );
      canvas.drawRRect(
        hookRRect,
        Paint()..color = const Color(0xFFE7F5F7),
      );
      canvas.drawRRect(
        hookRRect,
        Paint()
          ..color = tealDark
          ..style = PaintingStyle.stroke
          ..strokeWidth = 2.8,
      );
    }

    // Các chấm / ký hiệu ngày bên trong tờ lịch
    final dotPaint = Paint()..color = tealDark;
    // Dấu cộng/ngôi sao nhỏ ở ô lịch thứ 2 hàng trên (giống ảnh mẫu)
    canvas.drawRRect(
      RRect.fromRectAndRadius(
        const Rect.fromLTWH(64.5, 29.0, 6.0, 2.4),
        const Radius.circular(1),
      ),
      dotPaint,
    );
    canvas.drawRRect(
      RRect.fromRectAndRadius(
        const Rect.fromLTWH(66.3, 27.2, 2.4, 6.0),
        const Radius.circular(1),
      ),
      dotPaint,
    );
    // Các ô vuông ngày còn lại
    for (final rect in const <Rect>[
      Rect.fromLTWH(56.0, 36.5, 4.6, 4.6),
      Rect.fromLTWH(65.0, 36.5, 4.6, 4.6),
      Rect.fromLTWH(56.0, 44.0, 4.6, 3.8),
    ]) {
      canvas.drawRRect(
        RRect.fromRectAndRadius(rect, const Radius.circular(1.3)),
        dotPaint,
      );
    }

    // 2. Dấu cộng y tế bo góc tròn mềm đặt đè lên cạnh trái của tờ lịch
    final crossPath = _buildRoundedCrossPath(
      cx: 31.0,
      cy: 36.0,
      armSpan: 22.0,
      armHalfThickness: 7.4,
      cornerRadius: 4.5,
    );

    // Viền hào quang nhẹ tách dấu cộng khỏi tờ lịch phía sau
    canvas.drawPath(
      crossPath,
      Paint()
        ..color = const Color(0xFFCDE9ED)
        ..style = PaintingStyle.stroke
        ..strokeWidth = 6.2
        ..strokeJoin = StrokeJoin.round,
    );

    // Nền sáng bên trong dấu cộng
    canvas.drawPath(
      crossPath,
      Paint()..color = const Color(0xFFF3FBFC),
    );

    // Viền chính của dấu cộng
    canvas.drawPath(
      crossPath,
      Paint()
        ..color = tealMid
        ..style = PaintingStyle.stroke
        ..strokeWidth = 3.5
        ..strokeJoin = StrokeJoin.round,
    );

    // 3. Chiếc lá mềm uốn chéo ở chính tâm dấu cộng (đúng chi tiết trong ảnh mẫu)
    final leafUpper = Path()
      ..moveTo(21.5, 42.5)
      ..cubicTo(22.5, 31.5, 30.0, 27.5, 40.8, 29.8)
      ..cubicTo(34.0, 33.0, 27.5, 36.8, 21.5, 42.5)
      ..close();
    canvas.drawPath(leafUpper, Paint()..color = tealDark);

    final leafLower = Path()
      ..moveTo(22.5, 43.2)
      ..cubicTo(29.0, 38.0, 35.0, 34.2, 41.2, 31.2)
      ..cubicTo(39.2, 40.5, 31.8, 44.5, 22.5, 43.2)
      ..close();
    canvas.drawPath(leafLower, Paint()..color = tealLeaf);

    canvas.restore();
  }

  static Path _buildRoundedCrossPath({
    required double cx,
    required double cy,
    required double armSpan,
    required double armHalfThickness,
    required double cornerRadius,
  }) {
    final t = armHalfThickness;
    final s = armSpan;
    final r = cornerRadius;

    final p = Path()
      // Cánh trên
      ..moveTo(cx - t + r, cy - s)
      ..lineTo(cx + t - r, cy - s)
      ..quadraticBezierTo(cx + t, cy - s, cx + t, cy - s + r)
      ..lineTo(cx + t, cy - t)
      // Cánh phải
      ..lineTo(cx + s - r, cy - t)
      ..quadraticBezierTo(cx + s, cy - t, cx + s, cy - t + r)
      ..lineTo(cx + s, cy + t - r)
      ..quadraticBezierTo(cx + s, cy + t, cx + s - r, cy + t)
      ..lineTo(cx + t, cy + t)
      // Cánh dưới
      ..lineTo(cx + t, cy + s - r)
      ..quadraticBezierTo(cx + t, cy + s, cx + t - r, cy + s)
      ..lineTo(cx - t + r, cy + s)
      ..quadraticBezierTo(cx - t, cy + s, cx - t, cy + s - r)
      ..lineTo(cx - t, cy + t)
      // Cánh trái
      ..lineTo(cx - s + r, cy + t)
      ..quadraticBezierTo(cx - s, cy + t, cx - s, cy + t - r)
      ..lineTo(cx - s, cy - t + r)
      ..quadraticBezierTo(cx - s, cy - t, cx - s + r, cy - t)
      ..lineTo(cx - t, cy - t)
      // Khép về cánh trên
      ..lineTo(cx - t, cy - s + r)
      ..quadraticBezierTo(cx - t, cy - s, cx - t + r, cy - s)
      ..close();
    return p;
  }

  @override
  bool shouldRepaint(covariant CustomPainter oldDelegate) => false;
}

/// Logo chữ G 4 màu của Google vẽ chính xác theo vector SVG trong file HTML mẫu.
class GoogleLogoMark extends StatelessWidget {
  const GoogleLogoMark({super.key, this.size = 19});

  final double size;

  @override
  Widget build(BuildContext context) {
    return RepaintBoundary(
      child: CustomPaint(
        size: Size.square(size),
        painter: const _GoogleLogoPainter(),
      ),
    );
  }
}

class _GoogleLogoPainter extends CustomPainter {
  const _GoogleLogoPainter();

  @override
  void paint(Canvas canvas, Size size) {
    final s = size.width / 24.0;
    canvas.save();
    canvas.scale(s);

    // Path 1: Đỏ (#EA4335)
    final red = Path()
      ..moveTo(12, 5.38)
      ..cubicTo(13.62, 5.38, 15.06, 5.94, 16.21, 7.02)
      ..lineTo(19.36, 3.87)
      ..cubicTo(17.45, 2.09, 14.97, 1.0, 12.0, 1.0)
      ..cubicTo(7.7, 1.0, 3.99, 3.47, 2.18, 7.07)
      ..lineTo(5.84, 9.91)
      ..cubicTo(6.71, 7.31, 9.14, 5.38, 12.0, 5.38)
      ..close();
    canvas.drawPath(red, Paint()..color = const Color(0xFFEA4335));

    // Path 2: Xanh dương (#4285F4)
    final blue = Path()
      ..moveTo(22.56, 12.25)
      ..cubicTo(22.56, 11.47, 22.49, 10.72, 22.36, 10.0)
      ..lineTo(12.0, 10.0)
      ..lineTo(12.0, 14.26)
      ..lineTo(17.92, 14.26)
      ..cubicTo(17.66, 15.63, 16.88, 16.79, 15.71, 17.57)
      ..lineTo(15.71, 20.34)
      ..lineTo(19.28, 20.34)
      ..cubicTo(21.36, 18.42, 22.56, 15.6, 22.56, 12.25)
      ..close();
    canvas.drawPath(blue, Paint()..color = const Color(0xFF4285F4));

    // Path 3: Vàng (#FBBC05)
    final yellow = Path()
      ..moveTo(5.84, 14.09)
      ..cubicTo(5.62, 13.43, 5.49, 12.73, 5.49, 12.0)
      ..cubicTo(5.49, 11.27, 5.62, 10.57, 5.84, 9.91)
      ..lineTo(5.84, 7.07)
      ..lineTo(2.18, 7.07)
      ..cubicTo(1.43, 8.55, 1.0, 10.22, 1.0, 12.0)
      ..cubicTo(1.0, 13.78, 1.43, 15.45, 2.18, 16.93)
      ..lineTo(5.84, 14.09)
      ..close();
    canvas.drawPath(yellow, Paint()..color = const Color(0xFFFBBC05));

    // Path 4: Xanh lá (#34A853)
    final green = Path()
      ..moveTo(12.0, 23.0)
      ..cubicTo(14.97, 23.0, 17.46, 22.02, 19.28, 20.34)
      ..lineTo(15.71, 17.57)
      ..cubicTo(14.73, 18.23, 13.48, 18.63, 12.0, 18.63)
      ..cubicTo(9.14, 18.63, 6.71, 16.7, 5.84, 14.1)
      ..lineTo(2.18, 14.1)
      ..lineTo(2.18, 16.94)
      ..cubicTo(3.99, 20.53, 7.7, 23.0, 12.0, 23.0)
      ..close();
    canvas.drawPath(green, Paint()..color = const Color(0xFF34A853));

    canvas.restore();
  }

  @override
  bool shouldRepaint(covariant CustomPainter oldDelegate) => false;
}
