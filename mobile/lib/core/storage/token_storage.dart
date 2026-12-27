import 'package:flutter_secure_storage/flutter_secure_storage.dart';

/// Giao diện trừu tượng lưu trữ JWT trong vùng bảo mật phần cứng (Keychain / Keystore).
/// Tuyệt đối không dùng SharedPreferences để lưu JWT theo quy định `auth.md`.
abstract interface class TokenStorage {
  Future<String?> readToken();
  Future<void> writeToken(String token);
  Future<void> clearToken();
}

class SecureTokenStorage implements TokenStorage {
  const SecureTokenStorage([FlutterSecureStorage? storage])
      : _storage = storage ?? const FlutterSecureStorage();

  static const String _tokenKey = 'ms_token';
  final FlutterSecureStorage _storage;

  @override
  Future<String?> readToken() async {
    final value = await _storage.read(key: _tokenKey);
    if (value == null || value.trim().isEmpty) {
      return null;
    }
    return value.trim();
  }

  @override
  Future<void> writeToken(String token) {
    return _storage.write(key: _tokenKey, value: token.trim());
  }

  @override
  Future<void> clearToken() {
    return _storage.delete(key: _tokenKey);
  }
}

/// Bộ nhớ tạm trong RAM phục vụ Unit / Widget Test.
class InMemoryTokenStorage implements TokenStorage {
  InMemoryTokenStorage([this._token]);

  String? _token;

  @override
  Future<String?> readToken() async => _token;

  @override
  Future<void> writeToken(String token) async {
    _token = token.trim();
  }

  @override
  Future<void> clearToken() async {
    _token = null;
  }
}
