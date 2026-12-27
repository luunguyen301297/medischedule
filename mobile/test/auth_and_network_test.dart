import 'dart:convert';
import 'dart:typed_data';

import 'package:dio/dio.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:medischedule_app/core/network/api_error.dart';
import 'package:medischedule_app/core/network/core_providers.dart';
import 'package:medischedule_app/core/storage/token_storage.dart';
import 'package:medischedule_app/features/assistant/data/catalog_repository.dart';
import 'package:medischedule_app/features/auth/state/auth_session_notifier.dart';

/// Adapter giả lập HTTP ở tầng Dio để kiểm thử đầy đủ Interceptor JWT + 401 + body lỗi Backend.
class _FakeHttpClientAdapter implements HttpClientAdapter {
  _FakeHttpClientAdapter(this.handler);

  final ResponseBody Function(RequestOptions options) handler;

  @override
  Future<ResponseBody> fetch(
    RequestOptions options,
    Stream<Uint8List>? requestStream,
    Future<void>? cancelFuture,
  ) async {
    return handler(options);
  }

  @override
  void close({bool force = false}) {}
}

ResponseBody _jsonResponse(int statusCode, Object body) {
  return ResponseBody.fromString(
    jsonEncode(body),
    statusCode,
    headers: <String, List<String>>{
      Headers.contentTypeHeader: <String>[Headers.jsonContentType],
    },
  );
}

void main() {
  group('MsApiError & Dio Interceptor (AC-04, AC-06, AC-07)', () {
    test('AC-04: Đọc đúng {code, message, fields} tiếng Việt từ Backend', () {
      final dioErr = DioException(
        requestOptions: RequestOptions(path: '/auth/login'),
        response: Response<dynamic>(
          requestOptions: RequestOptions(path: '/auth/login'),
          statusCode: 401,
          data: <String, dynamic>{
            'code': 'BAD_CREDENTIALS',
            'message': 'Tài khoản hoặc mật khẩu không đúng',
            'fields': <String, String>{'login': 'Không hợp lệ'},
          },
        ),
        type: DioExceptionType.badResponse,
      );

      final parsed = MsApiError.from(dioErr);
      expect(parsed.code, 'BAD_CREDENTIALS');
      expect(parsed.message, 'Tài khoản hoặc mật khẩu không đúng');
      expect(parsed.statusCode, 401);
      expect(parsed.fields['login'], 'Không hợp lệ');
    });

    test('AC-04: Trả thông báo mặc định tiếng Việt khi mất kết nối mạng', () {
      final dioErr = DioException(
        requestOptions: RequestOptions(path: '/public/specialties'),
        type: DioExceptionType.connectionError,
      );

      final parsed = MsApiError.from(dioErr);
      expect(parsed.message, 'Không kết nối được máy chủ');
    });

    test(
      'AC-06: Giữ phiên hợp lệ cho PATIENT và tự xóa JWT + về Guest khi gặp 401',
      () async {
        final tokenStorage = InMemoryTokenStorage('valid-patient-jwt');
        var force401 = false;
        String? capturedAuthHeader;

        final container = ProviderContainer(
          overrides: [
            tokenStorageProvider.overrideWithValue(tokenStorage),
            apiBaseUrlProvider.overrideWithValue('http://localhost:8085/api'),
          ],
        );
        addTearDown(container.dispose);

        final dio = container.read(dioProvider);
        dio.httpClientAdapter = _FakeHttpClientAdapter((options) {
          capturedAuthHeader = options.headers['Authorization']?.toString();
          if (force401) {
            return _jsonResponse(401, <String, dynamic>{
              'code': 'UNAUTHORIZED',
              'message': 'Chưa đăng nhập hoặc phiên đã hết hạn',
            });
          }
          if (options.path.endsWith('/auth/me')) {
            return _jsonResponse(200, <String, dynamic>{
              'id': 42,
              'email': 'benhnhan@medischedule.vn',
              'fullName': 'Nguyễn Thị Bình',
              'phone': '0901234567',
              'role': 'PATIENT',
              'enabled': true,
            });
          }
          return _jsonResponse(200, const <dynamic>[]);
        });

        await container.read(authSessionProvider.notifier).restoreSession();
        final authenticated = container.read(authSessionProvider);
        expect(authenticated.isAuthenticated, isTrue);
        expect(authenticated.user?.fullName, 'Nguyễn Thị Bình');
        expect(capturedAuthHeader, 'Bearer valid-patient-jwt');

        // Giả lập token hết hạn -> API bất kỳ trả 401
        force401 = true;
        await expectLater(
          container.read(catalogRepositoryProvider).fetchSpecialties(),
          throwsA(isA<DioException>()),
        );
        await Future<void>.delayed(Duration.zero);

        expect(await tokenStorage.readToken(), isNull);
        expect(container.read(authSessionProvider).isAuthenticated, isFalse);
      },
    );

    test(
      'AC-07: Chặn tài khoản nhân viên (DOCTOR / ADMIN) dùng nhầm app Bệnh nhân và xóa ngay token',
      () async {
        final tokenStorage = InMemoryTokenStorage();
        final container = ProviderContainer(
          overrides: [
            tokenStorageProvider.overrideWithValue(tokenStorage),
            apiBaseUrlProvider.overrideWithValue('http://localhost:8085/api'),
          ],
        );
        addTearDown(container.dispose);

        final dio = container.read(dioProvider);
        dio.httpClientAdapter = _FakeHttpClientAdapter((options) {
          if (options.path.endsWith('/auth/login')) {
            return _jsonResponse(200, <String, dynamic>{
              'accessToken': 'staff-jwt-should-be-cleared',
              'tokenType': 'Bearer',
              'expiresIn': 28800,
              'mfaRequired': false,
              'user': <String, dynamic>{
                'id': 1,
                'email': 'admin@medischedule.local',
                'fullName': 'Quản trị viên',
                'role': 'ADMIN',
                'enabled': true,
              },
            });
          }
          return _jsonResponse(200, <String, dynamic>{
            'id': 1,
            'email': 'admin@medischedule.local',
            'fullName': 'Quản trị viên',
            'role': 'ADMIN',
            'enabled': true,
          });
        });

        final ok = await container.read(authSessionProvider.notifier).signIn(
              login: 'admin@medischedule.local',
              password: 'secret',
            );

        expect(ok, isFalse);
        expect(await tokenStorage.readToken(), isNull);
        final session = container.read(authSessionProvider);
        expect(session.isAuthenticated, isFalse);
        expect(
          session.noticeMessage,
          AuthSessionState.staffBlockedMessage,
        );
      },
    );
  });
}
