import 'package:flutter/material.dart';

import '../../core/theme/ms_palette.dart';
import 'ms_button.dart';
import 'ms_flat_card.dart';

/// Khối hiển thị hợp nhất cho trạng thái Rỗng (`Empty`) và Lỗi (`Error`) với nút hành động rõ ràng.
class MsStateView extends StatelessWidget {
  const MsStateView({
    super.key,
    required this.icon,
    required this.title,
    required this.description,
    this.actionLabel,
    this.onAction,
    this.isError = false,
  });

  const MsStateView.empty({
    super.key,
    required this.title,
    required this.description,
    this.icon = Icons.inbox_outlined,
    this.actionLabel,
    this.onAction,
  }) : isError = false;

  const MsStateView.error({
    super.key,
    required this.description,
    this.title = 'Không tải được dữ liệu',
    this.icon = Icons.cloud_off_outlined,
    this.actionLabel = 'Thử lại',
    this.onAction,
  }) : isError = true;

  final IconData icon;
  final String title;
  final String description;
  final String? actionLabel;
  final VoidCallback? onAction;
  final bool isError;

  @override
  Widget build(BuildContext context) {
    final textTheme = Theme.of(context).textTheme;
    final iconBg = isError ? MsPalette.errorSoft : MsPalette.primarySoft;
    final iconColor = isError ? MsPalette.error : MsPalette.primary;

    return MsFlatCard(
      padding: const EdgeInsets.symmetric(horizontal: 20, vertical: 24),
      borderColor: isError
          ? MsPalette.error.withValues(alpha: 0.35)
          : MsPalette.border,
      child: Column(
        mainAxisSize: MainAxisSize.min,
        children: [
          Container(
            width: 52,
            height: 52,
            decoration: BoxDecoration(
              color: iconBg,
              shape: BoxShape.circle,
            ),
            child: Icon(icon, size: 26, color: iconColor),
          ),
          const SizedBox(height: 14),
          Text(
            title,
            textAlign: TextAlign.center,
            style: textTheme.titleMedium,
          ),
          const SizedBox(height: 6),
          Text(
            description,
            textAlign: TextAlign.center,
            style: textTheme.bodyMedium,
          ),
          if (actionLabel != null && onAction != null) ...[
            const SizedBox(height: 16),
            MsButton(
              label: actionLabel!,
              icon: isError ? Icons.refresh : null,
              variant: isError
                  ? MsButtonVariant.primary
                  : MsButtonVariant.secondary,
              onPressed: onAction,
            ),
          ],
        ],
      ),
    );
  }
}
