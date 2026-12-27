import 'package:flutter/foundation.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../appointments/models/appointment_models.dart';
import '../data/booking_repository.dart';
import '../models/booking_models.dart';

@immutable
class BookingDoctorsQuery {
  const BookingDoctorsQuery({
    required this.date,
    required this.shiftId,
    this.specialtyId,
  });

  final String date;
  final int shiftId;
  final int? specialtyId;

  @override
  bool operator ==(Object other) {
    return identical(this, other) ||
        (other is BookingDoctorsQuery &&
            other.date == date &&
            other.shiftId == shiftId &&
            other.specialtyId == specialtyId);
  }

  @override
  int get hashCode => Object.hash(date, shiftId, specialtyId);
}

final publicDoctorsProvider = FutureProvider<List<PublicDoctorModel>>(
  (ref) => ref.watch(bookingRepositoryProvider).fetchPublicDoctors(),
  retry: (retryCount, error) => null,
);

final bookingShiftsProvider = FutureProvider<List<BookingShiftModel>>(
  (ref) => ref.watch(bookingRepositoryProvider).fetchBookingShifts(),
  retry: (retryCount, error) => null,
);

final designationFeesProvider = FutureProvider<List<DesignationFeeModel>>(
  (ref) => ref.watch(bookingRepositoryProvider).fetchDesignationFees(),
  retry: (retryCount, error) => null,
);

final bookingDoctorsProvider =
    FutureProvider.family<List<BookingDoctorModel>, BookingDoctorsQuery>(
  (ref, query) => ref.watch(bookingRepositoryProvider).fetchBookingDoctors(
        date: query.date,
        shiftId: query.shiftId,
        specialtyId: query.specialtyId,
      ),
  retry: (retryCount, error) => null,
);

/// Lưu giữ phiếu hẹn vừa đặt gần nhất trong phiên trên thiết bị
/// (giúp Khách chưa đăng nhập vẫn mở lại được Mã QR Phiếu hẹn ở Tab 2).
class RecentGuestPassNotifier extends Notifier<QrPassData?> {
  @override
  QrPassData? build() => null;

  void savePass(QrPassData pass) {
    state = pass;
  }

  void clear() {
    state = null;
  }
}

final recentGuestPassProvider =
    NotifierProvider<RecentGuestPassNotifier, QrPassData?>(
  RecentGuestPassNotifier.new,
);
