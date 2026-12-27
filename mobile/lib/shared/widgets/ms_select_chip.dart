import 'package:flutter/material.dart';

import '../../core/theme/ms_palette.dart';
import '../../core/theme/ms_theme.dart';

/// Chip chọn phẳng cho gợi ý câu hỏi AI, chuyên khoa, khung giờ hoặc hồ sơ người khám.
/// Đảm bảo chiều cao vùng chạm tối thiểu `48dp` chuẩn trợ năng y tế.
class MsSelectChip extends StatelessWidget {
  const MsSelectChip({
    super.key,
    required this.label,
    required this.selected,
    required this.onTap,
    this.icon,
    this.enabled = true,
  });

  final String label;
  final bool selected;
  final VoidCallback? onTap;
  final IconData? icon;
  final bool enabled;

  @override
  Widget build(BuildContext context) {
    final radius = BorderRadius.circular(MsTheme.radiusMd);
    final bgColor = !enabled
        ? MsPalette.surface
        : (selected ? MsPalette.primarySoft : MsPalette.surface);
    final borderColor = !enabled
        ? MsPalette.border
        : (selected ? MsPalette.primary : MsPalette.border);
    final textColor = !enabled
        ? MsPalette.inkSoft.withValues(alpha: 0.6)
        : (selected ? MsPalette.primary : MsPalette.ink);

    return Semantics(
      selected: selected,
      button: true,
      enabled: enabled,
      label: label,
      child: Material(
        color: bgColor,
        elevation: 0,
        shape: RoundedRectangleBorder(
          borderRadius: radius,
          side: BorderSide(
            color: borderColor,
            width: selected ? 1.5 : 1,
          ),
        ),
        child: InkWell(
          onTap: enabled ? onTap : null,
          borderRadius: radius,
          child: ConstrainedBox(
            constraints: const BoxConstraints(minHeight: MsTheme.minTouchSize),
            child: Padding(
              padding: const EdgeInsets.symmetric(horizontal: 14, vertical: 10),
              child: Row(
                mainAxisSize: MainAxisSize.min,
                children: [
                  if (selected) ...[
                    const Icon(
                      Icons.check_circle_outline,
                      size: 18,
                      color: MsPalette.primary,
                    ),
                    const SizedBox(width: 6),
                  ] else if (icon != null) ...[
                    Icon(icon, size: 18, color: textColor),
                    const SizedBox(width: 6),
                  ],
                  Flexible(
                    child: Text(
                      label,
                      style: Theme.of(context).textTheme.titleSmall?.copyWith(
                            color: textColor,
                            fontWeight:
                                selected ? FontWeight.w600 : FontWeight.w500,
                          ),
                    ),
                  ),
                ],
              ),
            ),
          ),
        ),
      ),
    );
  }
}
