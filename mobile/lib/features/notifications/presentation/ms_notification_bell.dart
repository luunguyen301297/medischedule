import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';

import '../../../core/theme/ms_palette.dart';
import '../../auth/state/auth_session_notifier.dart';
import '../state/notifications_providers.dart';

/// Biểu tượng Chuông thông báo khu Bệnh nhân (`>= 48x48 dp`), hiển thị số lượng chưa đọc (`AC-15`).
class MsNotificationBell extends ConsumerWidget {
  const MsNotificationBell({super.key});

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final session = ref.watch(authSessionProvider);
    if (!session.isAuthenticated) {
      return const SizedBox.shrink();
    }

    final unreadCount =
        ref.watch(unreadNotificationCountProvider).asData?.value ?? 0;
    final badgeLabel = unreadCount > 99 ? '99+' : '$unreadCount';

    return Semantics(
      button: true,
      label: unreadCount > 0
          ? 'Thông báo, có $unreadCount thông báo chưa đọc'
          : 'Thông báo',
      child: IconButton(
        tooltip: 'Thông báo',
        constraints: const BoxConstraints(minWidth: 48, minHeight: 48),
        onPressed: () => context.push('/notifications'),
        icon: Stack(
          clipBehavior: Clip.none,
          children: [
            const Icon(
              Icons.notifications_outlined,
              color: MsPalette.ink,
              size: 24,
            ),
            if (unreadCount > 0)
              Positioned(
                right: -5,
                top: -4,
                child: Container(
                  padding: const EdgeInsets.symmetric(
                    horizontal: 5,
                    vertical: 1.5,
                  ),
                  constraints: const BoxConstraints(minWidth: 18),
                  decoration: BoxDecoration(
                    color: MsPalette.error,
                    borderRadius: BorderRadius.circular(10),
                    border: Border.all(color: MsPalette.surface, width: 1.5),
                  ),
                  child: Text(
                    badgeLabel,
                    textAlign: TextAlign.center,
                    style: Theme.of(context).textTheme.labelSmall?.copyWith(
                          color: MsPalette.onPrimary,
                          fontSize: 10.5,
                          fontWeight: FontWeight.w700,
                          height: 1.1,
                        ),
                  ),
                ),
              ),
          ],
        ),
      ),
    );
  }
}
