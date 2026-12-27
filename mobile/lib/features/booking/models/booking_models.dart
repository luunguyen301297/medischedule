import 'package:flutter/foundation.dart';

import '../../../core/utils/clinic_date_utils.dart';

/// Bác sĩ đang hoạt động trong danh mục công khai (`GET /api/public/doctors`).
@immutable
class PublicDoctorModel {
  const PublicDoctorModel({
    required this.userId,
    required this.fullName,
    this.degree,
    this.specialtyName,
    this.avatarUrl,
    this.licenseNo,
    this.acceptsDesignation = false,
  });

  final int userId;
  final String fullName;
  final String? degree;
  final String? specialtyName;
  final String? avatarUrl;
  final String? licenseNo;
  final bool acceptsDesignation;

  String get displayTitle {
    if (degree != null && degree!.trim().isNotEmpty) {
      return '${degree!.trim()} $fullName';
    }
    return fullName;
  }

  factory PublicDoctorModel.fromJson(Map<String, dynamic> json) {
    return PublicDoctorModel(
      userId: (json['userId'] as num?)?.toInt() ?? 0,
      fullName: (json['fullName'] ?? '').toString(),
      degree: json['degree']?.toString(),
      specialtyName: json['specialtyName']?.toString(),
      avatarUrl: json['avatarUrl']?.toString(),
      licenseNo: json['licenseNo']?.toString(),
      acceptsDesignation: json['acceptsDesignation'] as bool? ?? false,
    );
  }
}

/// Buổi khám đang mở (`GET /api/public/booking/shifts`).
@immutable
class BookingShiftModel {
  const BookingShiftModel({
    required this.id,
    required this.name,
    required this.startTime,
    required this.endTime,
  });

  final int id;
  final String name;
  final String startTime;
  final String endTime;

  String get timeRangeLabel {
    final start = ClinicDateUtils.extractHhMm(startTime) ?? startTime;
    final end = ClinicDateUtils.extractHhMm(endTime) ?? endTime;
    return '$start – $end';
  }

  factory BookingShiftModel.fromJson(Map<String, dynamic> json) {
    return BookingShiftModel(
      id: (json['id'] as num?)?.toInt() ?? 0,
      name: (json['name'] ?? '').toString(),
      startTime: (json['startTime'] ?? '').toString(),
      endTime: (json['endTime'] ?? '').toString(),
    );
  }
}

/// Bác sĩ trực trong một ngày + buổi khám (`GET /api/public/booking/doctors`).
@immutable
class BookingDoctorModel {
  const BookingDoctorModel({
    required this.userId,
    required this.fullName,
    this.specialtyId,
    this.specialtyName,
  });

  final int userId;
  final String fullName;
  final int? specialtyId;
  final String? specialtyName;

  factory BookingDoctorModel.fromJson(Map<String, dynamic> json) {
    return BookingDoctorModel(
      userId: (json['userId'] as num?)?.toInt() ?? 0,
      fullName: (json['fullName'] ?? '').toString(),
      specialtyId: (json['specialtyId'] as num?)?.toInt(),
      specialtyName: json['specialtyName']?.toString(),
    );
  }
}

/// Phụ phí chỉ định bác sĩ theo chuyên khoa (`GET /api/public/designation-fees`).
@immutable
class DesignationFeeModel {
  const DesignationFeeModel({
    required this.specialtyId,
    required this.fee,
  });

  final int specialtyId;
  final num fee;

  factory DesignationFeeModel.fromJson(Map<String, dynamic> json) {
    return DesignationFeeModel(
      specialtyId: (json['specialtyId'] as num?)?.toInt() ?? 0,
      fee: (json['fee'] as num?) ?? 0,
    );
  }
}

/// Kết quả đặt lịch thành công (`POST /api/public/bookings` hoặc `POST /api/bookings`).
@immutable
class BookingResultModel {
  const BookingResultModel({
    required this.bookingCode,
    required this.visitDate,
    required this.patientName,
    required this.phone,
    this.workShiftName,
    this.workShiftStart,
    this.workShiftEnd,
    this.startAt,
    this.doctorName,
    this.specialtyName,
  });

  final String bookingCode;
  final String visitDate;
  final String? workShiftName;
  final String? workShiftStart;
  final String? workShiftEnd;
  final String? startAt;
  final String? doctorName;
  final String? specialtyName;
  final String patientName;
  final String phone;

  String? get expectedTimeHhMm => ClinicDateUtils.extractHhMm(startAt);

  factory BookingResultModel.fromJson(Map<String, dynamic> json) {
    return BookingResultModel(
      bookingCode: (json['bookingCode'] ?? '').toString(),
      visitDate: (json['visitDate'] ?? '').toString(),
      workShiftName: json['workShiftName']?.toString(),
      workShiftStart: json['workShiftStart']?.toString(),
      workShiftEnd: json['workShiftEnd']?.toString(),
      startAt: json['startAt']?.toString(),
      doctorName: json['doctorName']?.toString(),
      specialtyName: json['specialtyName']?.toString(),
      patientName: (json['patientName'] ?? '').toString(),
      phone: (json['phone'] ?? '').toString(),
    );
  }
}

/// Kết quả gửi yêu cầu đặt đích danh bác sĩ (`POST /api/public/doctor-requests` / `POST /api/doctor-requests`).
@immutable
class DoctorRequestResultModel {
  const DoctorRequestResultModel({
    required this.id,
    required this.doctorUserId,
    required this.doctorName,
    required this.date,
    required this.workShiftName,
    required this.fullName,
    required this.phone,
    required this.status,
  });

  final int id;
  final int doctorUserId;
  final String doctorName;
  final String date;
  final String workShiftName;
  final String fullName;
  final String phone;
  final String status;

  factory DoctorRequestResultModel.fromJson(Map<String, dynamic> json) {
    return DoctorRequestResultModel(
      id: (json['id'] as num?)?.toInt() ?? 0,
      doctorUserId: (json['doctorUserId'] as num?)?.toInt() ?? 0,
      doctorName: (json['doctorName'] ?? '').toString(),
      date: (json['date'] ?? '').toString(),
      workShiftName: (json['workShiftName'] ?? '').toString(),
      fullName: (json['fullName'] ?? '').toString(),
      phone: (json['phone'] ?? '').toString(),
      status: (json['status'] ?? '').toString(),
    );
  }
}
