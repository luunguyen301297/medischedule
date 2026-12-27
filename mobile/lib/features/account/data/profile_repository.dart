import 'package:dio/dio.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../../core/network/core_providers.dart';
import '../models/patient_profile_model.dart';

abstract interface class ProfileRepository {
  /// Trả về `null` khi tài khoản mới chưa có hồ sơ bệnh nhân (`204 No Content`).
  Future<PatientProfileModel?> fetchMyProfile();

  Future<PatientProfileModel> updateMyProfile(PatientProfileUpdateBody body);
}

class DioProfileRepository implements ProfileRepository {
  const DioProfileRepository(this._dio);

  final Dio _dio;

  @override
  Future<PatientProfileModel?> fetchMyProfile() async {
    final response = await _dio.get<dynamic>('/patient/profiles/me');
    if (response.statusCode == 204 || response.data == null) {
      return null;
    }
    final raw = response.data;
    if (raw is Map<String, dynamic>) {
      return PatientProfileModel.fromJson(raw);
    }
    if (raw is Map) {
      return PatientProfileModel.fromJson(Map<String, dynamic>.from(raw));
    }
    return null;
  }

  @override
  Future<PatientProfileModel> updateMyProfile(
    PatientProfileUpdateBody body,
  ) async {
    final response = await _dio.put<Map<String, dynamic>>(
      '/patient/profiles/me',
      data: body.toJson(),
    );
    return PatientProfileModel.fromJson(response.data ?? const {});
  }
}

final profileRepositoryProvider = Provider<ProfileRepository>((ref) {
  return DioProfileRepository(ref.watch(dioProvider));
});
