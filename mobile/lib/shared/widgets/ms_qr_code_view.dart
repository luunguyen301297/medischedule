import 'package:flutter/material.dart';
import 'package:qr/qr.dart';

import '../../core/theme/ms_palette.dart';
import '../../core/theme/ms_theme.dart';

/// Hiển thị Mã QR phẳng chuẩn ISO/IEC 18004 sắc nét (`elevation: 0`, quiet-zone 4 modules)
/// để máy quét quang học tại quầy lễ tân đọc nhanh `bookingCode`.
class MsQrCodeView extends StatelessWidget {
  const MsQrCodeView({
    super.key,
    required this.data,
    this.size = 196,
    this.semanticLabel,
  });

  final String data;
  final double size;
  final String? semanticLabel;

  @override
  Widget build(BuildContext context) {
    final normalized = data.trim().isEmpty ? 'MEDISCHEDULE' : data.trim();
    final qrCode = QrCode(
      payload: QrPayload.fromString(normalized),
      errorCorrectLevel: QrErrorCorrectLevel.medium,
    );
    final qrImage = QrImage(qrCode);

    return Semantics(
      image: true,
      label: semanticLabel ?? 'Mã QR phiếu hẹn $normalized',
      child: Container(
        width: size,
        height: size,
        padding: const EdgeInsets.all(12),
        decoration: BoxDecoration(
          color: MsPalette.surface,
          borderRadius: BorderRadius.circular(MsTheme.radiusMd),
          border: Border.all(color: MsPalette.border, width: 1.5),
        ),
        child: CustomPaint(
          painter: _MsQrMatrixPainter(qrImage: qrImage),
        ),
      ),
    );
  }
}

class _MsQrMatrixPainter extends CustomPainter {
  const _MsQrMatrixPainter({required this.qrImage});

  final QrImage qrImage;

  @override
  void paint(Canvas canvas, Size size) {
    final count = qrImage.moduleCount;
    if (count <= 0) return;

    // Quiet zone 2 modules mỗi cạnh kết hợp với padding 12dp bên ngoài đạt chuẩn đọc máy quét
    const quietModules = 2;
    final totalModules = count + quietModules * 2;
    final cellSize = size.shortestSide / totalModules;
    final paint = Paint()
      ..color = MsPalette.ink
      ..style = PaintingStyle.fill
      ..isAntiAlias = false;

    for (var row = 0; row < count; row++) {
      for (var col = 0; col < count; col++) {
        if (qrImage.isDark(row, col)) {
          final left = (col + quietModules) * cellSize;
          final top = (row + quietModules) * cellSize;
          // Nới nhẹ 0.35px để triệt tiêu khe trắng mảnh giữa các pixel khi scale lẻ
          canvas.drawRect(
            Rect.fromLTWH(left, top, cellSize + 0.35, cellSize + 0.35),
            paint,
          );
        }
      }
    }
  }

  @override
  bool shouldRepaint(covariant _MsQrMatrixPainter oldDelegate) {
    return oldDelegate.qrImage != qrImage;
  }
}
