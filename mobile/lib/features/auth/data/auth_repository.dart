import 'package:dio/dio.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../../core/network/core_providers.dart';
import '../models/auth_models.dart';

abstract interface class AuthRepository {
  Future<TokenResponseModel> login({
    required String login,
    required String password,
  });

  Future<TokenResponseModel> register({
    required String fullName,
    required String email,
    required String phone,
    required String password,
  });

  Future<UserModel> fetchMe();
}

class DioAuthRepository implements AuthRepository {
  const DioAuthRepository(this._dio);

  final Dio _dio;

  @override
  Future<TokenResponseModel> login({
    required String login,
    required String password,
  }) async {
    final response = await _dio.post<Map<String, dynamic>>(
      '/auth/login',
      data: <String, dynamic>{
        'login': login.trim(),
        'password': password,
      },
    );
    return TokenResponseModel.fromJson(response.data ?? const {});
  }

  @override
  Future<TokenResponseModel> register({
    required String fullName,
    required String email,
    required String phone,
    required String password,
  }) async {
    final response = await _dio.post<Map<String, dynamic>>(
      '/auth/register',
      data: <String, dynamic>{
        'fullName': fullName.trim(),
        'email': email.trim(),
        'phone': phone.trim(),
        'password': password,
      },
    );
    return TokenResponseModel.fromJson(response.data ?? const {});
  }

  @override
  Future<UserModel> fetchMe() async {
    final response = await _dio.get<Map<String, dynamic>>('/auth/me');
    return UserModel.fromJson(response.data ?? const {});
  }
}

final authRepositoryProvider = Provider<AuthRepository>((ref) {
  return DioAuthRepository(ref.watch(dioProvider));
});
