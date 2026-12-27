import 'package:flutter/foundation.dart';

/// Hồ sơ bệnh nhân cá nhân của tài khoản đang đăng nhập (`GET /api/patient/profiles/me`).
@immutable
class PatientProfileModel {
  const PatientProfileModel({
    required this.id,
    required this.patientCode,
    required this.fullName,
    this.dateOfBirth,
    this.gender,
    this.nationalId,
    this.phone,
    this.address,
    this.bhytNumber,
    this.bhytValidTo,
    this.bhytRate,
    this.allergyNote,
  });

  final int id;
  final String patientCode;
  final String fullName;
  final String? dateOfBirth;
  final String? gender;
  final String? nationalId;
  final String? phone;
  final String? address;
  final String? bhytNumber;
  final String? bhytValidTo;
  final int? bhytRate;
  final String? allergyNote;

  /// Có số thẻ BHYT nhưng chưa có mức hưởng => đang chờ quầy lễ tân xác nhận (`AC-03`).
  bool get isBhytPendingVerification =>
      bhytNumber != null && bhytNumber!.trim().isNotEmpty && bhytRate == null;

  factory PatientProfileModel.fromJson(Map<String, dynamic> json) {
    return PatientProfileModel(
      id: (json['id'] as num?)?.toInt() ?? 0,
      patientCode: (json['patientCode'] ?? '').toString(),
      fullName: (json['fullName'] ?? '').toString(),
      dateOfBirth: json['dateOfBirth']?.toString(),
      gender: json['gender']?.toString(),
      nationalId: json['nationalId']?.toString(),
      phone: json['phone']?.toString(),
      address: json['address']?.toString(),
      bhytNumber: json['bhytNumber']?.toString(),
      bhytValidTo: json['bhytValidTo']?.toString(),
      bhytRate: (json['bhytRate'] as num?)?.toInt(),
      allergyNote: json['allergyNote']?.toString(),
    );
  }
}

/// Dữ liệu gửi cập nhật hồ sơ cá nhân (`PUT /api/patient/profiles/me`).
@immutable
class PatientProfileUpdateBody {
  const PatientProfileUpdateBody({
    required this.fullName,
    required this.phone,
    this.dateOfBirth,
    this.gender,
    this.nationalId,
    this.address,
    this.bhytNumber,
    this.bhytValidTo,
    this.allergyNote,
  });

  final String fullName;
  final String phone;
  final String? dateOfBirth;
  final String? gender;
  final String? nationalId;
  final String? address;
  final String? bhytNumber;
  final String? bhytValidTo;
  final String? allergyNote;

  Map<String, dynamic> toJson() {
    String? clean(String? v) {
      final t = v?.trim();
      return (t == null || t.isEmpty) ? null : t;
    }

    return <String, dynamic>{
      'fullName': fullName.trim(),
      'phone': phone.trim(),
      'dateOfBirth': clean(dateOfBirth),
      'gender': clean(gender),
      'nationalId': clean(nationalId),
      'address': clean(address),
      'bhytNumber': clean(bhytNumber),
      'bhytValidTo': clean(bhytValidTo),
      'allergyNote': clean(allergyNote),
    };
  }
}
