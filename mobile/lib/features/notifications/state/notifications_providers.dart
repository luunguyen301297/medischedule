import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../auth/state/auth_session_notifier.dart';
import '../data/notifications_repository.dart';
import '../models/notification_models.dart';

/// Số lượng thông báo chưa đọc trên biểu tượng Chuông (`0` khi chưa đăng nhập).
final unreadNotificationCountProvider = FutureProvider<int>(
  (ref) async {
    final session = ref.watch(authSessionProvider);
    if (!session.isAuthenticated) {
      return 0;
    }
    return ref.watch(notificationsRepositoryProvider).fetchUnreadCount();
  },
  retry: (retryCount, error) => null,
);

class NotificationsListNotifier
    extends AsyncNotifier<List<NotificationItemModel>> {
  @override
  Future<List<NotificationItemModel>> build() async {
    final session = ref.watch(authSessionProvider);
    if (!session.isAuthenticated) {
      return const <NotificationItemModel>[];
    }
    return ref.watch(notificationsRepositoryProvider).fetchNotifications();
  }

  Future<void> markIdsRead(List<int> ids) async {
    if (ids.isEmpty) return;
    await ref.read(notificationsRepositoryProvider).markRead(ids);
    final current = state.asData?.value;
    if (current != null) {
      final idSet = ids.toSet();
      state = AsyncData<List<NotificationItemModel>>(
        current
            .map((e) => idSet.contains(e.id) ? e.copyWith(read: true) : e)
            .toList(growable: false),
      );
    }
    ref.invalidate(unreadNotificationCountProvider);
  }

  Future<void> markAllRead() async {
    final current = state.asData?.value ?? const <NotificationItemModel>[];
    final unreadIds = current
        .where((e) => !e.read)
        .map((e) => e.id)
        .take(100)
        .toList(growable: false);
    if (unreadIds.isEmpty) return;
    await markIdsRead(unreadIds);
  }
}

final notificationsListProvider = AsyncNotifierProvider<
    NotificationsListNotifier, List<NotificationItemModel>>(
  NotificationsListNotifier.new,
  retry: (retryCount, error) => null,
);
