import 'package:dio/dio.dart';

/// Chuẩn hóa lỗi trả về từ Backend Spring Boot (`{code, message, fields}`)
/// tương đương `errorMessage`, `errorCode`, `fieldErrors` trong `web/src/shared/api/http.ts`.
class MsApiError implements Exception {
  const MsApiError({
    required this.message,
    this.code,
    this.statusCode,
    this.fields = const <String, String>{},
  });

  static const String defaultNetworkMessage = 'Không kết nối được máy chủ';

  final String message;
  final String? code;
  final int? statusCode;
  final Map<String, String> fields;

  factory MsApiError.from(Object error) {
    if (error is MsApiError) {
      return error;
    }
    if (error is DioException) {
      final status = error.response?.statusCode;
      final data = error.response?.data;
      if (data is Map) {
        final rawMessage = data['message'];
        final rawCode = data['code'];
        final rawFields = data['fields'];
        final parsedFields = <String, String>{};
        if (rawFields is Map) {
          for (final entry in rawFields.entries) {
            if (entry.key != null && entry.value != null) {
              parsedFields[entry.key.toString()] = entry.value.toString();
            }
          }
        }
        final messageText = rawMessage?.toString().trim();
        if (messageText != null && messageText.isNotEmpty) {
          return MsApiError(
            message: messageText,
            code: rawCode?.toString(),
            statusCode: status,
            fields: parsedFields,
          );
        }
      }
      return MsApiError(
        message: defaultNetworkMessage,
        statusCode: status,
      );
    }
    return const MsApiError(message: defaultNetworkMessage);
  }

  @override
  String toString() => message;
}
