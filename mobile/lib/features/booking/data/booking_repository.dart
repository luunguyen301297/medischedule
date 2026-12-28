import 'package:dio/dio.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../../core/network/core_providers.dart';
import '../models/booking_models.dart';

abstract interface class BookingRepository {
  Future<List<PublicDoctorModel>> fetchPublicDoctors();

  Future<List<BookingShiftModel>> fetchBookingShifts();

  Future<List<BookingDoctorModel>> fetchBookingDoctors({
    required String date,
    required int shiftId,
    int? specialtyId,
  });

  Future<List<DesignationFeeModel>> fetchDesignationFees();

  Future<BookingResultModel> createGuestBooking({
    required String date,
    required int workShiftId,
    required String fullName,
    required String phone,
    int? specialtyId,
    int? doctorUserId,
    String? symptoms,
  });

  Future<BookingResultModel> createPatientBooking({
    required String date,
    required int workShiftId,
    int? specialtyId,
    int? doctorUserId,
    String? symptoms,
    String? otherFullName,
    String? otherPhone,
  });

  Future<DoctorRequestResultModel> createDoctorRequest({
    required bool isAuthenticatedPatient,
    required int doctorUserId,
    required String date,
    required int workShiftId,
    String? fullName,
    String? phone,
    String? symptoms,
  });
}

class DioBookingRepository implements BookingRepository {
  const DioBookingRepository(this._dio);

  final Dio _dio;

  @override
  Future<List<PublicDoctorModel>> fetchPublicDoctors() async {
    final response = await _dio.get<List<dynamic>>('/public/doctors');
    final list = response.data ?? const <dynamic>[];
    return list
        .whereType<Map>()
        .map((e) => PublicDoctorModel.fromJson(Map<String, dynamic>.from(e)))
        .toList(growable: false);
  }

  @override
  Future<List<BookingShiftModel>> fetchBookingShifts() async {
    final response = await _dio.get<List<dynamic>>('/public/booking/shifts');
    final list = response.data ?? const <dynamic>[];
    return list
        .whereType<Map>()
        .map((e) => BookingShiftModel.fromJson(Map<String, dynamic>.from(e)))
        .toList(growable: false);
  }

  @override
  Future<List<BookingDoctorModel>> fetchBookingDoctors({
    required String date,
    required int shiftId,
    int? specialtyId,
  }) async {
    final response = await _dio.get<List<dynamic>>(
      '/public/booking/doctors',
      queryParameters: <String, dynamic>{
        'date': date,
        'shiftId': shiftId,
        'specialtyId': ?specialtyId,
      },
    );
    final list = response.data ?? const <dynamic>[];
    return list
        .whereType<Map>()
        .map((e) => BookingDoctorModel.fromJson(Map<String, dynamic>.from(e)))
        .toList(growable: false);
  }

  @override
  Future<List<DesignationFeeModel>> fetchDesignationFees() async {
    final response = await _dio.get<List<dynamic>>('/public/designation-fees');
    final list = response.data ?? const <dynamic>[];
    return list
        .whereType<Map>()
        .map((e) => DesignationFeeModel.fromJson(Map<String, dynamic>.from(e)))
        .toList(growable: false);
  }

  @override
  Future<BookingResultModel> createGuestBooking({
    required String date,
    required int workShiftId,
    required String fullName,
    required String phone,
    int? specialtyId,
    int? doctorUserId,
    String? symptoms,
  }) async {
    final cleanSymptoms = symptoms?.trim();
    final response = await _dio.post<Map<String, dynamic>>(
      '/public/bookings',
      data: <String, dynamic>{
        'date': date,
        'workShiftId': workShiftId,
        'fullName': fullName.trim(),
        'phone': phone.trim(),
        'specialtyId': ?specialtyId,
        'doctorUserId': ?doctorUserId,
        if (cleanSymptoms != null && cleanSymptoms.isNotEmpty)
          'symptoms': cleanSymptoms,
      },
    );
    return BookingResultModel.fromJson(response.data ?? const {});
  }

  @override
  Future<BookingResultModel> createPatientBooking({
    required String date,
    required int workShiftId,
    int? specialtyId,
    int? doctorUserId,
    String? symptoms,
    String? otherFullName,
    String? otherPhone,
  }) async {
    final cleanSymptoms = symptoms?.trim();
    final cleanOtherName = otherFullName?.trim();
    final cleanOtherPhone = otherPhone?.trim();

    final response = await _dio.post<Map<String, dynamic>>(
      '/bookings',
      data: <String, dynamic>{
        'date': date,
        'workShiftId': workShiftId,
        'specialtyId': ?specialtyId,
        'doctorUserId': ?doctorUserId,
        'channel': 'APP',
        if (cleanSymptoms != null && cleanSymptoms.isNotEmpty)
          'symptoms': cleanSymptoms,
        if (cleanOtherName != null && cleanOtherName.isNotEmpty)
          'other': <String, dynamic>{
            'fullName': cleanOtherName,
            if (cleanOtherPhone != null && cleanOtherPhone.isNotEmpty)
              'phone': cleanOtherPhone,
          },
      },
    );
    return BookingResultModel.fromJson(response.data ?? const {});
  }

  @override
  Future<DoctorRequestResultModel> createDoctorRequest({
    required bool isAuthenticatedPatient,
    required int doctorUserId,
    required String date,
    required int workShiftId,
    String? fullName,
    String? phone,
    String? symptoms,
  }) async {
    final cleanSymptoms = symptoms?.trim();
    final response = await _dio.post<Map<String, dynamic>>(
      isAuthenticatedPatient ? '/doctor-requests' : '/public/doctor-requests',
      data: <String, dynamic>{
        'doctorUserId': doctorUserId,
        'date': date,
        'workShiftId': workShiftId,
        if (!isAuthenticatedPatient && fullName != null)
          'fullName': fullName.trim(),
        if (!isAuthenticatedPatient && phone != null) 'phone': phone.trim(),
        if (cleanSymptoms != null && cleanSymptoms.isNotEmpty)
          'symptoms': cleanSymptoms,
      },
    );
    return DoctorRequestResultModel.fromJson(response.data ?? const {});
  }
}

final bookingRepositoryProvider = Provider<BookingRepository>((ref) {
  return DioBookingRepository(ref.watch(dioProvider));
});
