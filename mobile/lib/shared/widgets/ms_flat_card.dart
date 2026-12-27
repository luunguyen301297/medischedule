import 'package:flutter/material.dart';

import '../../core/theme/ms_palette.dart';
import '../../core/theme/ms_theme.dart';

/// Thẻ phẳng chuẩn MediSchedule: nền trắng, viền `1dp` `#D5E7EC`, bo góc `8dp`, không đổ bóng.
class MsFlatCard extends StatelessWidget {
  const MsFlatCard({
    super.key,
    required this.child,
    this.padding = const EdgeInsets.all(16),
    this.backgroundColor,
    this.borderColor,
    this.onTap,
    this.semanticLabel,
  });

  final Widget child;
  final EdgeInsetsGeometry padding;
  final Color? backgroundColor;
  final Color? borderColor;
  final VoidCallback? onTap;
  final String? semanticLabel;

  @override
  Widget build(BuildContext context) {
    final radius = BorderRadius.circular(MsTheme.radiusMd);
    final bg = backgroundColor ?? Theme.of(context).colorScheme.surface;
    final border = borderColor ?? MsPalette.border;

    Widget content = Padding(
      padding: padding,
      child: child,
    );

    if (onTap != null) {
      content = ConstrainedBox(
        constraints: const BoxConstraints(minHeight: MsTheme.minTouchSize),
        child: InkWell(
          onTap: onTap,
          borderRadius: radius,
          child: content,
        ),
      );
    }

    final card = Material(
      color: bg,
      elevation: 0,
      shadowColor: Colors.transparent,
      surfaceTintColor: Colors.transparent,
      shape: RoundedRectangleBorder(
        borderRadius: radius,
        side: BorderSide(color: border),
      ),
      child: content,
    );

    if (semanticLabel != null) {
      return Semantics(
        label: semanticLabel,
        button: onTap != null,
        child: card,
      );
    }
    return card;
  }
}
