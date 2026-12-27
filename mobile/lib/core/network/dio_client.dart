import 'package:dio/dio.dart';
import 'package:flutter/foundation.dart';

import '../config/app_config.dart';
import '../storage/token_storage.dart';

/// Tạo Dio instance tập trung duy nhất cho toàn ứng dụng:
/// - Tự đính kèm `Authorization: Bearer <token>` nếu có trong `TokenStorage`
/// - Tự động xóa token và thông báo thu hồi phiên khi nhận `401` (trừ endpoint `/auth/login`).
Dio createMsDio({
  required TokenStorage tokenStorage,
  String? baseUrl,
  AsyncCallback? onUnauthorized,
}) {
  final dio = Dio(
    BaseOptions(
      baseUrl: baseUrl ?? AppConfig.apiBaseUrl,
      connectTimeout: const Duration(seconds: 12),
      receiveTimeout: const Duration(seconds: 15),
      headers: const <String, String>{
        'Accept': 'application/json',
        'Content-Type': 'application/json',
      },
    ),
  );

  dio.interceptors.add(
    InterceptorsWrapper(
      onRequest: (options, handler) async {
        final token = await tokenStorage.readToken();
        if (token != null && token.isNotEmpty) {
          options.headers['Authorization'] = 'Bearer $token';
        }
        handler.next(options);
      },
      onError: (err, handler) async {
        final path = err.requestOptions.path;
        final isAuthAttempt = path.contains('/auth/login') ||
            path.contains('/auth/register') ||
            path.contains('/auth/doctor/');
        if (err.response?.statusCode == 401 && !isAuthAttempt) {
          await tokenStorage.clearToken();
          if (onUnauthorized != null) {
            await onUnauthorized();
          }
        }
        handler.next(err);
      },
    ),
  );

  return dio;
}
