import 'package:flutter/foundation.dart';

import '../../../core/utils/clinic_date_utils.dart';
import '../../booking/models/booking_models.dart';

/// Số lần đổi lịch tối đa (khớp `MAX_RESCHEDULES = 2` trên Backend & Web).
const int kMaxReschedules = 2;

/// Người khám dùng để lọc danh sách lịch hẹn (`MyPerson` từ `/api/patient/appointments`).
@immutable
class MyPersonModel {
  const MyPersonModel({
    required this.key,
    required this.fullName,
    required this.forSelf,
  });

  final String key;
  final String fullName;
  final bool forSelf;

  factory MyPersonModel.fromJson(Map<String, dynamic> json) {
    return MyPersonModel(
      key: (json['key'] ?? '').toString(),
      fullName: (json['fullName'] ?? '').toString(),
      forSelf: json['forSelf'] as bool? ?? false,
    );
  }
}

/// Một dòng lịch hẹn của tài khoản Bệnh nhân (`MyAppointment` từ `/api/patient/appointments`).
@immutable
class MyAppointmentModel {
  const MyAppointmentModel({
    required this.id,
    required this.bookingCode,
    required this.visitDate,
    required this.status,
    required this.channel,
    required this.designated,
    required this.patientName,
    required this.forSelf,
    required this.personKey,
    required this.hasRecord,
    required this.cancellable,
    required this.rescheduleCount,
    required this.reschedulable,
    this.workShiftName,
    this.workShiftStart,
    this.workShiftEnd,
    this.startAt,
    this.designationFee,
    this.doctorName,
    this.specialtyName,
    this.roomName,
    this.queueNumber,
    this.checkedInAt,
    this.symptoms,
    this.cancelReason,
    this.cancelledAt,
    this.createdAt,
    this.patientId,
    this.cancelDeadline,
    this.workShiftId,
    this.specialtyId,
    this.doctorUserId,
    this.confirmedAt,
    this.confirmNote,
  });

  final int id;
  final String bookingCode;
  final String visitDate;
  final String? workShiftName;
  final String? workShiftStart;
  final String? workShiftEnd;
  final String? startAt;
  final String status;
  final String channel;
  final bool designated;
  final num? designationFee;
  final String? doctorName;
  final String? specialtyName;
  final String? roomName;
  final int? queueNumber;
  final String? checkedInAt;
  final String? symptoms;
  final String? cancelReason;
  final String? cancelledAt;
  final String? createdAt;
  final int? patientId;
  final String patientName;
  final bool forSelf;
  final String personKey;
  final bool hasRecord;
  final bool cancellable;
  final String? cancelDeadline;
  final int? workShiftId;
  final int? specialtyId;
  final int? doctorUserId;
  final int rescheduleCount;
  final bool reschedulable;
  final String? confirmedAt;
  final String? confirmNote;

  bool get isConfirmed => confirmedAt != null && confirmedAt!.isNotEmpty;

  bool get isUpcoming =>
      status == 'BOOKED' || status == 'CHECKED_IN' || status == 'IN_PROGRESS';

  bool get isTodayActive =>
      (status == 'BOOKED' ||
          status == 'CHECKED_IN' ||
          status == 'IN_PROGRESS') &&
      ClinicDateUtils.isToday(visitDate);

  int get remainingReschedules =>
      (kMaxReschedules - rescheduleCount).clamp(0, kMaxReschedules);

  String? get expectedTimeHhMm => ClinicDateUtils.extractHhMm(startAt);

  String get statusLabelVi {
    return switch (status) {
      'BOOKED' => 'Đã đặt lịch',
      'CHECKED_IN' => 'Đã tiếp đón',
      'IN_PROGRESS' => 'Đang khám',
      'DONE' => 'Đã khám xong',
      'CANCELLED' => 'Đã hủy',
      'NO_SHOW' => 'Vắng mặt',
      _ => status,
    };
  }

  QrPassData toQrPassData() {
    return QrPassData(
      bookingCode: bookingCode,
      patientName: patientName,
      visitDate: visitDate,
      workShiftName: workShiftName,
      workShiftStart: workShiftStart,
      workShiftEnd: workShiftEnd,
      startAt: startAt,
      doctorName: doctorName,
      specialtyName: specialtyName,
      roomName: roomName,
      queueNumber: queueNumber,
    );
  }

  factory MyAppointmentModel.fromJson(Map<String, dynamic> json) {
    return MyAppointmentModel(
      id: (json['id'] as num?)?.toInt() ?? 0,
      bookingCode: (json['bookingCode'] ?? '').toString(),
      visitDate: (json['visitDate'] ?? '').toString(),
      workShiftName: json['workShiftName']?.toString(),
      workShiftStart: json['workShiftStart']?.toString(),
      workShiftEnd: json['workShiftEnd']?.toString(),
      startAt: json['startAt']?.toString(),
      status: (json['status'] ?? 'BOOKED').toString(),
      channel: (json['channel'] ?? '').toString(),
      designated: json['designated'] as bool? ?? false,
      designationFee: json['designationFee'] as num?,
      doctorName: json['doctorName']?.toString(),
      specialtyName: json['specialtyName']?.toString(),
      roomName: json['roomName']?.toString(),
      queueNumber: (json['queueNumber'] as num?)?.toInt(),
      checkedInAt: json['checkedInAt']?.toString(),
      symptoms: json['symptoms']?.toString(),
      cancelReason: json['cancelReason']?.toString(),
      cancelledAt: json['cancelledAt']?.toString(),
      createdAt: json['createdAt']?.toString(),
      patientId: (json['patientId'] as num?)?.toInt(),
      patientName: (json['patientName'] ?? '').toString(),
      forSelf: json['forSelf'] as bool? ?? true,
      personKey: (json['personKey'] ?? '').toString(),
      hasRecord: json['hasRecord'] as bool? ?? false,
      cancellable: json['cancellable'] as bool? ?? false,
      cancelDeadline: json['cancelDeadline']?.toString(),
      workShiftId: (json['workShiftId'] as num?)?.toInt(),
      specialtyId: (json['specialtyId'] as num?)?.toInt(),
      doctorUserId: (json['doctorUserId'] as num?)?.toInt(),
      rescheduleCount: (json['rescheduleCount'] as num?)?.toInt() ?? 0,
      reschedulable: json['reschedulable'] as bool? ?? false,
      confirmedAt: json['confirmedAt']?.toString(),
      confirmNote: json['confirmNote']?.toString(),
    );
  }
}

/// Dữ liệu tổng hợp trả về từ `GET /api/patient/appointments`.
@immutable
class MyAppointmentsResponse {
  const MyAppointmentsResponse({
    required this.cancelBeforeHours,
    required this.people,
    required this.items,
  });

  final int cancelBeforeHours;
  final List<MyPersonModel> people;
  final List<MyAppointmentModel> items;

  factory MyAppointmentsResponse.fromJson(Map<String, dynamic> json) {
    final rawPeople = json['people'];
    final rawItems = json['items'];
    return MyAppointmentsResponse(
      cancelBeforeHours: (json['cancelBeforeHours'] as num?)?.toInt() ?? 4,
      people: rawPeople is List
          ? rawPeople
              .whereType<Map>()
              .map((e) => MyPersonModel.fromJson(Map<String, dynamic>.from(e)))
              .toList(growable: false)
          : const <MyPersonModel>[],
      items: rawItems is List
          ? rawItems
              .whereType<Map>()
              .map(
                (e) =>
                    MyAppointmentModel.fromJson(Map<String, dynamic>.from(e)),
              )
              .toList(growable: false)
          : const <MyAppointmentModel>[],
    );
  }
}

/// Dữ liệu dùng chung để hiển thị Thẻ Phiếu hẹn & Mã QR Check-in (`QrPassSheet`)
/// cho cả Khách vừa đặt lịch lẫn Bệnh nhân xem từ danh sách Lịch hẹn.
@immutable
class QrPassData {
  const QrPassData({
    required this.bookingCode,
    required this.patientName,
    required this.visitDate,
    this.phone,
    this.workShiftName,
    this.workShiftStart,
    this.workShiftEnd,
    this.startAt,
    this.doctorName,
    this.specialtyName,
    this.roomName,
    this.queueNumber,
  });

  final String bookingCode;
  final String patientName;
  final String visitDate;
  final String? phone;
  final String? workShiftName;
  final String? workShiftStart;
  final String? workShiftEnd;
  final String? startAt;
  final String? doctorName;
  final String? specialtyName;
  final String? roomName;
  final int? queueNumber;

  String? get expectedTimeHhMm => ClinicDateUtils.extractHhMm(startAt);

  factory QrPassData.fromBookingResult(BookingResultModel r) {
    return QrPassData(
      bookingCode: r.bookingCode,
      patientName: r.patientName,
      visitDate: r.visitDate,
      phone: r.phone,
      workShiftName: r.workShiftName,
      workShiftStart: r.workShiftStart,
      workShiftEnd: r.workShiftEnd,
      startAt: r.startAt,
      doctorName: r.doctorName,
      specialtyName: r.specialtyName,
    );
  }
}
