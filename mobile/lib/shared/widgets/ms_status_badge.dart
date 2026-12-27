import 'package:flutter/material.dart';

import '../../core/theme/ms_palette.dart';
import '../../core/theme/ms_status_tokens.dart';
import '../../core/theme/ms_theme.dart';

enum MsStatusTone { info, success, warning, error }

/// Nhãn trạng thái y tế phẳng: luôn kết hợp **Icon + Chữ** (không bao giờ chỉ dùng màu đơn lẻ).
class MsStatusBadge extends StatelessWidget {
  const MsStatusBadge({
    super.key,
    required this.label,
    this.tone = MsStatusTone.info,
    this.icon,
  });

  final String label;
  final MsStatusTone tone;
  final IconData? icon;

  @override
  Widget build(BuildContext context) {
    final tokens = MsStatusTokens.of(context);

    final (Color fg, Color bg, Color border, IconData defaultIcon) =
        switch (tone) {
      MsStatusTone.info => (
          MsPalette.primary,
          tokens.primarySoft,
          MsPalette.border,
          Icons.info_outline,
        ),
      MsStatusTone.success => (
          tokens.success,
          tokens.successSoft,
          tokens.success.withValues(alpha: 0.35),
          Icons.check_circle_outline,
        ),
      MsStatusTone.warning => (
          tokens.warning,
          tokens.warningSoft,
          tokens.warning.withValues(alpha: 0.35),
          Icons.schedule_outlined,
        ),
      MsStatusTone.error => (
          tokens.error,
          tokens.errorSoft,
          tokens.error.withValues(alpha: 0.35),
          Icons.error_outline,
        ),
    };

    return Semantics(
      label: 'Trạng thái: $label',
      child: Container(
        padding: const EdgeInsets.symmetric(horizontal: 10, vertical: 6),
        decoration: BoxDecoration(
          color: bg,
          borderRadius: BorderRadius.circular(MsTheme.radiusSm),
          border: Border.all(color: border),
        ),
        child: Row(
          mainAxisSize: MainAxisSize.min,
          children: [
            Icon(icon ?? defaultIcon, size: 15, color: fg),
            const SizedBox(width: 6),
            Flexible(
              child: Text(
                label,
                style: Theme.of(context).textTheme.labelMedium?.copyWith(
                      color: fg,
                      fontWeight: FontWeight.w600,
                    ),
              ),
            ),
          ],
        ),
      ),
    );
  }
}
