import 'package:flutter/foundation.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../../core/utils/clinic_date_utils.dart';
import '../../auth/state/auth_session_notifier.dart';
import '../../booking/state/booking_providers.dart';
import '../data/appointments_repository.dart';
import '../models/appointment_models.dart';

/// Một mốc nhắc lịch hẹn đã được lên lịch trên thiết bị (`24 giờ` và `2 giờ` trước giờ khám).
@immutable
class ScheduledReminderEntry {
  const ScheduledReminderEntry({
    required this.bookingCode,
    required this.patientName,
    required this.visitDate,
    required this.remind24hAtUtc,
    required this.remind2hAtUtc,
    this.workShiftName,
    this.expectedTimeHhMm,
  });

  final String bookingCode;
  final String patientName;
  final String visitDate;
  final String? workShiftName;
  final String? expectedTimeHhMm;
  final DateTime remind24hAtUtc;
  final DateTime remind2hAtUtc;
}

@immutable
class AppointmentReminderState {
  const AppointmentReminderState({
    this.enabled = true,
    this.entries = const <String, ScheduledReminderEntry>{},
  });

  final bool enabled;
  final Map<String, ScheduledReminderEntry> entries;

  bool hasReminderFor(String bookingCode) =>
      enabled && entries.containsKey(bookingCode);

  AppointmentReminderState copyWith({
    bool? enabled,
    Map<String, ScheduledReminderEntry>? entries,
  }) {
    return AppointmentReminderState(
      enabled: enabled ?? this.enabled,
      entries: entries ?? this.entries,
    );
  }
}

/// Quản lý đồng bộ lịch nhắc đến giờ hẹn (`24h` và `2h` trước giờ khám) trên thiết bị (`AC-16`).
class AppointmentReminderNotifier extends Notifier<AppointmentReminderState> {
  @override
  AppointmentReminderState build() {
    return const AppointmentReminderState();
  }

  void setEnabled(bool value) {
    state = state.copyWith(enabled: value);
  }

  void scheduleForPass(QrPassData pass) {
    final targetUtc = ClinicDateUtils.resolveAppointmentDateTimeUtc(
      visitDate: pass.visitDate,
      startAt: pass.startAt,
      workShiftStart: pass.workShiftStart,
    );
    if (targetUtc == null) return;

    final next = Map<String, ScheduledReminderEntry>.from(state.entries);
    next[pass.bookingCode] = ScheduledReminderEntry(
      bookingCode: pass.bookingCode,
      patientName: pass.patientName,
      visitDate: pass.visitDate,
      workShiftName: pass.workShiftName,
      expectedTimeHhMm: pass.expectedTimeHhMm,
      remind24hAtUtc: targetUtc.subtract(const Duration(hours: 24)),
      remind2hAtUtc: targetUtc.subtract(const Duration(hours: 2)),
    );
    state = state.copyWith(entries: next);
  }

  void removeByBookingCode(String bookingCode) {
    if (!state.entries.containsKey(bookingCode)) return;
    final next = Map<String, ScheduledReminderEntry>.from(state.entries)
      ..remove(bookingCode);
    state = state.copyWith(entries: next);
  }

  void syncFromAppointments(List<MyAppointmentModel> items) {
    final next = <String, ScheduledReminderEntry>{};
    for (final item in items) {
      if (item.status != 'BOOKED' && item.status != 'CHECKED_IN') {
        continue;
      }
      final targetUtc = ClinicDateUtils.resolveAppointmentDateTimeUtc(
        visitDate: item.visitDate,
        startAt: item.startAt,
        workShiftStart: item.workShiftStart,
      );
      if (targetUtc == null) continue;
      next[item.bookingCode] = ScheduledReminderEntry(
        bookingCode: item.bookingCode,
        patientName: item.patientName,
        visitDate: item.visitDate,
        workShiftName: item.workShiftName,
        expectedTimeHhMm: item.expectedTimeHhMm,
        remind24hAtUtc: targetUtc.subtract(const Duration(hours: 24)),
        remind2hAtUtc: targetUtc.subtract(const Duration(hours: 2)),
      );
    }
    state = state.copyWith(entries: next);
  }

  void clearAll() {
    state = state.copyWith(entries: const <String, ScheduledReminderEntry>{});
  }
}

final appointmentReminderProvider =
    NotifierProvider<AppointmentReminderNotifier, AppointmentReminderState>(
  AppointmentReminderNotifier.new,
);

/// Tải danh sách "Lịch hẹn của tôi" cho tài khoản `PATIENT` và đồng bộ lịch nhắc giờ hẹn.
final myAppointmentsProvider = FutureProvider<MyAppointmentsResponse?>(
  (ref) async {
    final session = ref.watch(authSessionProvider);
    if (!session.isAuthenticated) {
      return null;
    }
    final res =
        await ref.watch(appointmentsRepositoryProvider).fetchMyAppointments();
    Future<void>.microtask(() {
      ref
          .read(appointmentReminderProvider.notifier)
          .syncFromAppointments(res.items);
    });
    return res;
  },
  retry: (retryCount, error) => null,
);

/// Trả về phiếu hẹn diễn ra ngay trong ngày hôm nay (`AC-16`) để ghim thẻ nổi ở đầu Tab 1 & Tab 2.
final todayActivePassProvider = Provider<QrPassData?>((ref) {
  final session = ref.watch(authSessionProvider);
  if (session.isAuthenticated) {
    final data = ref.watch(myAppointmentsProvider).asData?.value;
    if (data == null) return null;
    for (final item in data.items) {
      if (item.isTodayActive) {
        return item.toQrPassData();
      }
    }
    return null;
  }

  final guestPass = ref.watch(recentGuestPassProvider);
  if (guestPass != null && ClinicDateUtils.isToday(guestPass.visitDate)) {
    return guestPass;
  }
  return null;
});
