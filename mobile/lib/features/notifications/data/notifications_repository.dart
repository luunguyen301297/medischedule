import 'package:dio/dio.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../../core/network/core_providers.dart';
import '../models/notification_models.dart';

abstract interface class NotificationsRepository {
  Future<int> fetchUnreadCount();

  Future<List<NotificationItemModel>> fetchNotifications({
    int page = 0,
    int size = 30,
  });

  Future<void> markRead(List<int> ids);
}

class DioNotificationsRepository implements NotificationsRepository {
  const DioNotificationsRepository(this._dio);

  final Dio _dio;

  @override
  Future<int> fetchUnreadCount() async {
    final response = await _dio.get<Map<String, dynamic>>(
      '/patient/notifications/unread-count',
    );
    return (response.data?['count'] as num?)?.toInt() ?? 0;
  }

  @override
  Future<List<NotificationItemModel>> fetchNotifications({
    int page = 0,
    int size = 30,
  }) async {
    final response = await _dio.get<Map<String, dynamic>>(
      '/patient/notifications',
      queryParameters: <String, dynamic>{
        'page': page,
        'size': size,
      },
    );
    final rawContent = response.data?['content'];
    if (rawContent is! List) return const <NotificationItemModel>[];
    return rawContent
        .whereType<Map>()
        .map(
          (e) => NotificationItemModel.fromJson(Map<String, dynamic>.from(e)),
        )
        .toList(growable: false);
  }

  @override
  Future<void> markRead(List<int> ids) async {
    if (ids.isEmpty) return;
    await _dio.post<void>(
      '/patient/notifications/read',
      data: <String, dynamic>{'ids': ids},
    );
  }
}

final notificationsRepositoryProvider =
    Provider<NotificationsRepository>((ref) {
  return DioNotificationsRepository(ref.watch(dioProvider));
});
