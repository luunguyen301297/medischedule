import 'package:flutter/foundation.dart';

/// Cấu hình kết nối môi trường cho ứng dụng di động MediSchedule.
abstract final class AppConfig {
  static const String _definedBaseUrl = String.fromEnvironment('API_BASE_URL');

  /// Địa chỉ gốc API Backend:
  /// - Ưu tiên `--dart-define=API_BASE_URL=...`
  /// - Android Emulator mặc định gọi host qua `10.0.2.2:8085`
  /// - iOS Simulator / Desktop / Web dev mặc định gọi `localhost:8085`
  static String get apiBaseUrl {
    if (_definedBaseUrl.trim().isNotEmpty) {
      return _definedBaseUrl.trim();
    }
    if (!kIsWeb && defaultTargetPlatform == TargetPlatform.android) {
      return 'http://10.0.2.2:8085/api';
    }
    return 'http://localhost:8085/api';
  }
}
