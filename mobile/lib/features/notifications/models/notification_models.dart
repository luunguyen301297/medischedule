import 'package:flutter/foundation.dart';

/// Một thông báo trong chuông khu Bệnh nhân (`GET /api/patient/notifications`).
@immutable
class NotificationItemModel {
  const NotificationItemModel({
    required this.id,
    required this.type,
    required this.content,
    required this.createdAt,
    required this.read,
    this.payload,
  });

  final int id;
  final String type;
  final String content;
  final String createdAt;
  final bool read;
  final Map<String, dynamic>? payload;

  NotificationItemModel copyWith({bool? read}) {
    return NotificationItemModel(
      id: id,
      type: type,
      content: content,
      createdAt: createdAt,
      read: read ?? this.read,
      payload: payload,
    );
  }

  factory NotificationItemModel.fromJson(Map<String, dynamic> json) {
    final rawPayload = json['payload'];
    return NotificationItemModel(
      id: (json['id'] as num?)?.toInt() ?? 0,
      type: (json['type'] ?? 'GENERAL').toString(),
      content: (json['content'] ?? '').toString(),
      createdAt: (json['createdAt'] ?? '').toString(),
      read: json['read'] as bool? ?? false,
      payload: rawPayload is Map
          ? Map<String, dynamic>.from(rawPayload)
          : null,
    );
  }
}
