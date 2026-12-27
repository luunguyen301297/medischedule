import 'package:dio/dio.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../../core/network/core_providers.dart';
import '../models/appointment_models.dart';

abstract interface class AppointmentsRepository {
  Future<MyAppointmentsResponse> fetchMyAppointments();

  Future<MyAppointmentModel> cancelAppointment({
    required int id,
    required String reason,
  });

  Future<MyAppointmentModel> rescheduleAppointment({
    required int id,
    required String date,
    required int workShiftId,
    int? specialtyId,
    int? doctorUserId,
  });
}

class DioAppointmentsRepository implements AppointmentsRepository {
  const DioAppointmentsRepository(this._dio);

  final Dio _dio;

  @override
  Future<MyAppointmentsResponse> fetchMyAppointments() async {
    final response =
        await _dio.get<Map<String, dynamic>>('/patient/appointments');
    return MyAppointmentsResponse.fromJson(response.data ?? const {});
  }

  @override
  Future<MyAppointmentModel> cancelAppointment({
    required int id,
    required String reason,
  }) async {
    final response = await _dio.post<Map<String, dynamic>>(
      '/patient/appointments/$id/cancel',
      data: <String, dynamic>{'reason': reason.trim()},
    );
    return MyAppointmentModel.fromJson(response.data ?? const {});
  }

  @override
  Future<MyAppointmentModel> rescheduleAppointment({
    required int id,
    required String date,
    required int workShiftId,
    int? specialtyId,
    int? doctorUserId,
  }) async {
    final response = await _dio.post<Map<String, dynamic>>(
      '/patient/appointments/$id/reschedule',
      data: <String, dynamic>{
        'date': date,
        'workShiftId': workShiftId,
        'specialtyId': ?specialtyId,
        'doctorUserId': ?doctorUserId,
      },
    );
    return MyAppointmentModel.fromJson(response.data ?? const {});
  }
}

final appointmentsRepositoryProvider = Provider<AppointmentsRepository>((ref) {
  return DioAppointmentsRepository(ref.watch(dioProvider));
});
