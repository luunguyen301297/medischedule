import 'package:flutter/material.dart';

import '../../core/theme/ms_palette.dart';
import '../../core/theme/ms_theme.dart';

enum MsButtonVariant { primary, secondary, danger }

/// Nút bấm phẳng chuẩn trợ năng y tế (`minHeight: 48dp`, `elevation: 0`),
/// tự khóa bấm đúp khi `isLoading == true`.
class MsButton extends StatelessWidget {
  const MsButton({
    super.key,
    required this.label,
    required this.onPressed,
    this.variant = MsButtonVariant.primary,
    this.icon,
    this.isLoading = false,
    this.fullWidth = false,
  });

  final String label;
  final VoidCallback? onPressed;
  final MsButtonVariant variant;
  final IconData? icon;
  final bool isLoading;
  final bool fullWidth;

  @override
  Widget build(BuildContext context) {
    final effectiveOnPressed = isLoading ? null : onPressed;

    final Widget labelChild = Row(
      mainAxisSize: fullWidth ? MainAxisSize.max : MainAxisSize.min,
      mainAxisAlignment: MainAxisAlignment.center,
      children: [
        if (isLoading) ...[
          SizedBox(
            width: 18,
            height: 18,
            child: CircularProgressIndicator(
              strokeWidth: 2,
              color: variant == MsButtonVariant.secondary
                  ? MsPalette.primary
                  : MsPalette.onPrimary,
            ),
          ),
          const SizedBox(width: 10),
        ] else if (icon != null) ...[
          Icon(icon, size: 18),
          const SizedBox(width: 8),
        ],
        Flexible(
          child: Text(
            label,
            textAlign: TextAlign.center,
          ),
        ),
      ],
    );

    final Widget button = switch (variant) {
      MsButtonVariant.primary => FilledButton(
          onPressed: effectiveOnPressed,
          child: labelChild,
        ),
      MsButtonVariant.secondary => OutlinedButton(
          onPressed: effectiveOnPressed,
          child: labelChild,
        ),
      MsButtonVariant.danger => FilledButton(
          onPressed: effectiveOnPressed,
          style: FilledButton.styleFrom(
            backgroundColor: MsPalette.error,
            foregroundColor: MsPalette.onPrimary,
            disabledBackgroundColor: MsPalette.border,
            disabledForegroundColor: MsPalette.inkSoft,
            elevation: 0,
            minimumSize: const Size(64, MsTheme.minTouchSize),
            shape: RoundedRectangleBorder(
              borderRadius: BorderRadius.circular(MsTheme.radiusMd),
            ),
          ),
          child: labelChild,
        ),
    };

    if (fullWidth) {
      return SizedBox(width: double.infinity, child: button);
    }
    return button;
  }
}
