import 'dart:convert';

import 'package:dio/dio.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../../core/network/core_providers.dart';
import '../../../core/network/sse/sse_client.dart';
import '../models/support_models.dart';

abstract interface class SupportRepository {
  Future<SupportThreadModel> fetchThread({int? before});

  Future<SupportMessageModel> sendMessage(String body);

  Future<void> markRead();

  Stream<SupportMessageModel> subscribeRealtimeMessages();
}

class DioSupportRepository implements SupportRepository {
  const DioSupportRepository(this._dio, this._sseClient);

  final Dio _dio;
  final MsSseClient _sseClient;

  @override
  Future<SupportThreadModel> fetchThread({int? before}) async {
    final response = await _dio.get<Map<String, dynamic>>(
      '/public/support/conversation',
      queryParameters: <String, dynamic>{
        'before': ?before,
      },
    );
    return SupportThreadModel.fromJson(response.data ?? const {});
  }

  @override
  Future<SupportMessageModel> sendMessage(String body) async {
    final response = await _dio.post<Map<String, dynamic>>(
      '/public/support/messages',
      data: <String, dynamic>{'body': body.trim()},
    );
    return SupportMessageModel.fromJson(response.data ?? const {});
  }

  @override
  Future<void> markRead() async {
    await _dio.post<void>('/public/support/read');
  }

  @override
  Stream<SupportMessageModel> subscribeRealtimeMessages() async* {
    await for (final event in _sseClient.getStream('/public/support/stream')) {
      if (event.event != 'message' || event.data.trim().isEmpty) {
        continue;
      }
      final decoded = jsonDecode(event.data);
      if (decoded is Map) {
        yield SupportMessageModel.fromJson(Map<String, dynamic>.from(decoded));
      }
    }
  }
}

final supportRepositoryProvider = Provider<SupportRepository>((ref) {
  return DioSupportRepository(
    ref.watch(dioProvider),
    ref.watch(sseClientProvider),
  );
});

