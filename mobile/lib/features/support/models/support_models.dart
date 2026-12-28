import 'package:flutter/foundation.dart';

/// Một tin nhắn trong hội thoại với Nhân viên Chăm sóc Khách hàng (`SupportDtos.CustomerMessage`).
@immutable
class SupportMessageModel {
  const SupportMessageModel({
    required this.id,
    required this.sender,
    required this.body,
    required this.createdAt,
  });

  final int id;
  final String sender; // 'CUSTOMER' | 'STAFF'
  final String body;
  final String createdAt;

  bool get isFromCustomer => sender == 'CUSTOMER';

  factory SupportMessageModel.fromJson(Map<String, dynamic> json) {
    return SupportMessageModel(
      id: (json['id'] as num?)?.toInt() ?? 0,
      sender: (json['sender'] ?? 'STAFF').toString(),
      body: (json['body'] ?? '').toString(),
      createdAt: (json['createdAt'] ?? '').toString(),
    );
  }
}

/// Thông tin cuộc trò chuyện CSKH hiện tại của Bệnh nhân (`SupportDtos.CustomerThread`).
@immutable
class SupportConversationInfo {
  const SupportConversationInfo({
    required this.id,
    required this.status,
    required this.customerUnread,
    required this.staffReplied,
  });

  final int id;
  final String status; // 'NEW' | 'OPEN' | 'CLOSED'
  final int customerUnread;
  final bool staffReplied;

  String get statusLabelVi {
    return switch (status) {
      'NEW' => 'Đang chờ nhân viên tiếp nhận',
      'OPEN' => 'Đang hỗ trợ trực tuyến',
      'CLOSED' => 'Đã hoàn tất hỗ trợ (nhắn tin để mở lại)',
      _ => status,
    };
  }

  factory SupportConversationInfo.fromJson(Map<String, dynamic> json) {
    return SupportConversationInfo(
      id: (json['id'] as num?)?.toInt() ?? 0,
      status: (json['status'] ?? 'NEW').toString(),
      customerUnread: (json['customerUnread'] as num?)?.toInt() ?? 0,
      staffReplied: json['staffReplied'] as bool? ?? false,
    );
  }
}

@immutable
class SupportThreadModel {
  const SupportThreadModel({
    required this.conversation,
    required this.messages,
    this.hasMore = false,
  });

  final SupportConversationInfo? conversation;
  final List<SupportMessageModel> messages;
  final bool hasMore;

  int get unreadCount => conversation?.customerUnread ?? 0;

  SupportMessageModel? get lastMessage =>
      messages.isEmpty ? null : messages.last;

  factory SupportThreadModel.fromJson(Map<String, dynamic> json) {
    final rawConv = json['conversation'];
    final rawMsgs = json['messages'];
    return SupportThreadModel(
      conversation: rawConv is Map
          ? SupportConversationInfo.fromJson(
              Map<String, dynamic>.from(rawConv),
            )
          : null,
      messages: rawMsgs is List
          ? rawMsgs
              .whereType<Map>()
              .map(
                (e) =>
                    SupportMessageModel.fromJson(Map<String, dynamic>.from(e)),
              )
              .toList(growable: false)
          : const <SupportMessageModel>[],
      hasMore: json['hasMore'] as bool? ?? false,
    );
  }
}

