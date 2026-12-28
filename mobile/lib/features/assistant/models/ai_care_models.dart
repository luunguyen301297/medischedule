import 'package:flutter/foundation.dart';

import '../../../core/utils/clinic_date_utils.dart';

/// Một tin nhắn gửi lên Backend AI (`AiChatDtos.ChatMessage`).
@immutable
class AiHistoryMessage {
  const AiHistoryMessage({
    required this.role,
    required this.content,
  });

  final String role; // 'user' | 'assistant'
  final String content;

  Map<String, dynamic> toJson() {
    final trimmed = content.trim();
    final safeContent =
        trimmed.length > 1000 ? trimmed.substring(0, 1000) : trimmed;
    return <String, dynamic>{
      'role': role,
      'content': safeContent,
    };
  }
}

/// Bác sĩ được Trợ lý AI đề xuất (`AiChatDtos.SuggestedDoctor`).
@immutable
class AiSuggestedDoctorModel {
  const AiSuggestedDoctorModel({
    required this.userId,
    required this.fullName,
    this.specialtyName,
    this.date,
    this.workShiftId,
    this.shiftName,
    this.startTime,
    this.endTime,
    this.lastVisit,
  });

  final int userId;
  final String fullName;
  final String? specialtyName;
  final String? date;
  final int? workShiftId;
  final String? shiftName;
  final String? startTime;
  final String? endTime;
  final String? lastVisit;

  factory AiSuggestedDoctorModel.fromJson(Map<String, dynamic> json) {
    return AiSuggestedDoctorModel(
      userId: (json['userId'] as num?)?.toInt() ?? 0,
      fullName: (json['fullName'] ?? '').toString(),
      specialtyName: json['specialtyName']?.toString(),
      date: json['date']?.toString(),
      workShiftId: (json['workShiftId'] as num?)?.toInt(),
      shiftName: json['shiftName']?.toString(),
      startTime: json['start']?.toString(),
      endTime: json['end']?.toString(),
      lastVisit: json['lastVisit']?.toString(),
    );
  }
}

/// Phiếu đặt lịch nháp do Trợ lý AI chuẩn bị để bệnh nhân chốt 1 chạm (`AiChatDtos.BookingDraft`).
@immutable
class AiBookingDraftModel {
  const AiBookingDraftModel({
    required this.date,
    required this.workShiftId,
    required this.shiftName,
    this.startTime,
    this.endTime,
    this.specialtyId,
    this.specialtyName,
    this.doctorUserId,
    this.doctorName,
    this.designationFee,
    this.note,
    this.selectedTime,
    this.freeTimes = const <String>[],
  });

  final String date;
  final int workShiftId;
  final String shiftName;
  final String? startTime;
  final String? endTime;
  final int? specialtyId;
  final String? specialtyName;
  final int? doctorUserId;
  final String? doctorName;
  final num? designationFee;
  final String? note;
  final String? selectedTime;
  final List<String> freeTimes;

  String get shiftHoursLabel {
    final s = ClinicDateUtils.extractHhMm(startTime);
    final e = ClinicDateUtils.extractHhMm(endTime);
    if (s != null && e != null) return '$s – $e';
    return shiftName;
  }

  factory AiBookingDraftModel.fromJson(Map<String, dynamic> json) {
    final rawTimes = json['freeTimes'];
    return AiBookingDraftModel(
      date: (json['date'] ?? '').toString(),
      workShiftId: (json['workShiftId'] as num?)?.toInt() ?? 0,
      shiftName: (json['shiftName'] ?? '').toString(),
      startTime: json['start']?.toString(),
      endTime: json['end']?.toString(),
      specialtyId: (json['specialtyId'] as num?)?.toInt(),
      specialtyName: json['specialtyName']?.toString(),
      doctorUserId: (json['doctorUserId'] as num?)?.toInt(),
      doctorName: json['doctorName']?.toString(),
      designationFee: json['designationFee'] as num?,
      note: json['note']?.toString(),
      selectedTime: ClinicDateUtils.extractHhMm(json['time']?.toString()),
      freeTimes: rawTimes is List
          ? rawTimes
              .map((e) => ClinicDateUtils.extractHhMm(e?.toString()) ?? '')
              .where((e) => e.isNotEmpty)
              .toList(growable: false)
          : const <String>[],
    );
  }
}

/// Kết quả hoàn chỉnh từ sự kiện `done` của AI (`AiChatDtos.ChatReply`).
@immutable
class AiChatReplyModel {
  const AiChatReplyModel({
    required this.reply,
    this.specialty,
    this.emergency = false,
    this.doctors = const <AiSuggestedDoctorModel>[],
    this.booking,
  });

  final String reply;
  final String? specialty;
  final bool emergency;
  final List<AiSuggestedDoctorModel> doctors;
  final AiBookingDraftModel? booking;

  factory AiChatReplyModel.fromJson(Map<String, dynamic> json) {
    final rawDocs = json['doctors'];
    final rawBooking = json['booking'];
    return AiChatReplyModel(
      reply: (json['reply'] ?? '').toString(),
      specialty: json['specialty']?.toString(),
      emergency: json['emergency'] as bool? ?? false,
      doctors: rawDocs is List
          ? rawDocs
              .whereType<Map>()
              .map(
                (e) => AiSuggestedDoctorModel.fromJson(
                  Map<String, dynamic>.from(e),
                ),
              )
              .toList(growable: false)
          : const <AiSuggestedDoctorModel>[],
      booking: rawBooking is Map
          ? AiBookingDraftModel.fromJson(Map<String, dynamic>.from(rawBooking))
          : null,
    );
  }
}

/// Dữ liệu tóm tắt từ hồ sơ bệnh án & đơn thuốc đang dùng để AI mở lời hỏi thăm chủ động (`AC-04`, `AC-05`).
@immutable
class PatientCareSummaryModel {
  const PatientCareSummaryModel({
    this.latestDiagnosis,
    this.latestVisitDate,
    this.latestDoctorName,
    this.followUpDate,
    this.activeDrugNames = const <String>[],
    this.abnormalLabName,
    this.abnormalLabFlag,
  });

  final String? latestDiagnosis;
  final String? latestVisitDate;
  final String? latestDoctorName;
  final String? followUpDate;
  final List<String> activeDrugNames;
  final String? abnormalLabName;
  final String? abnormalLabFlag;

  bool get hasActiveMedication => activeDrugNames.isNotEmpty;
  bool get hasMedicalHistory =>
      (latestDiagnosis != null && latestDiagnosis!.isNotEmpty) ||
      activeDrugNames.isNotEmpty ||
      abnormalLabName != null;
}

/// Lời hỏi thăm cá nhân hóa và các chip phản hồi 1 chạm trên màn Home & đầu khung Chat AI.
@immutable
class ProactiveCarePromptModel {
  const ProactiveCarePromptModel({
    required this.badgeLabel,
    required this.greetingQuestion,
    required this.quickChips,
    this.autoEnablePatientContext = false,
  });

  final String badgeLabel;
  final String greetingQuestion;
  final List<String> quickChips;
  final bool autoEnablePatientContext;
}

/// Thông tin liên hệ Chăm sóc Khách hàng của phòng khám (`GET /api/public/site-content/homepage`).
@immutable
class ClinicContactInfoModel {
  const ClinicContactInfoModel({
    required this.brandName,
    required this.hotline,
    required this.workingHours,
    required this.address,
  });

  static const ClinicContactInfoModel fallback = ClinicContactInfoModel(
    brandName: 'MediSchedule',
    hotline: '1900 6868',
    workingHours: 'T2 – T7: 7:00 – 20:00 · CN: 7:00 – 12:00',
    address: '125 Nguyễn Văn Linh, Phường Tân Phong, Quận 7, TP.HCM',
  );

  final String brandName;
  final String hotline;
  final String workingHours;
  final String address;

  factory ClinicContactInfoModel.fromHomepageJson(Map<String, dynamic> json) {
    final intro = json['intro'];
    if (intro is! Map) return fallback;
    String readOr(String key, String def) {
      final v = intro[key]?.toString().trim();
      return (v == null || v.isEmpty) ? def : v;
    }

    return ClinicContactInfoModel(
      brandName: readOr('brandName', fallback.brandName),
      hotline: readOr('hotline', fallback.hotline),
      workingHours: readOr('workingHours', fallback.workingHours),
      address: readOr('address', fallback.address),
    );
  }
}

