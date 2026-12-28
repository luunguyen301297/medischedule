import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../../core/utils/clinic_date_utils.dart';
import '../../appointments/models/appointment_models.dart';
import '../../appointments/state/appointments_providers.dart';
import '../../auth/state/auth_session_notifier.dart';
import '../data/visit_reviews_repository.dart';
import '../models/visit_review_model.dart';

/// Số ngày tối đa sau ngày khám được phép gửi đánh giá (`VisitReviewService.REVIEW_WINDOW_DAYS = 30`).
const int kReviewWindowDays = 30;

final myVisitReviewsProvider = FutureProvider<List<VisitReviewModel>>(
  (ref) async {
    final session = ref.watch(authSessionProvider);
    if (!session.isAuthenticated) return const <VisitReviewModel>[];
    return ref.watch(visitReviewsRepositoryProvider).fetchMyReviews();
  },
  retry: (retryCount, error) => null,
);

/// Ánh xạ `appointmentId -> VisitReviewModel` để tra nhanh trên từng thẻ lịch hẹn.
final visitReviewByAppointmentProvider =
    Provider<Map<int, VisitReviewModel>>((ref) {
  final list =
      ref.watch(myVisitReviewsProvider).asData?.value ??
          const <VisitReviewModel>[];
  return <int, VisitReviewModel>{
    for (final r in list) r.appointmentId: r,
  };
});

bool isWithinReviewWindow(String visitDateIso) {
  final visit = ClinicDateUtils.tryParseIsoDate(visitDateIso);
  final today = ClinicDateUtils.tryParseIsoDate(ClinicDateUtils.todayIso());
  if (visit == null || today == null) return false;
  final deadline = visit.add(const Duration(days: kReviewWindowDays));
  return !today.isAfter(deadline);
}

/// Danh sách các lượt khám `DONE` của chính bệnh nhân còn hạn `<= 30` ngày và chưa được đánh giá (`AC-12`, `AC-13`).
final pendingReviewAppointmentsProvider =
    Provider<List<MyAppointmentModel>>((ref) {
  final appts = ref.watch(myAppointmentsProvider).asData?.value?.items ??
      const <MyAppointmentModel>[];
  final reviewedMap = ref.watch(visitReviewByAppointmentProvider);

  return appts.where((a) {
    return a.status == 'DONE' &&
        a.forSelf &&
        a.patientId != null &&
        !reviewedMap.containsKey(a.id) &&
        isWithinReviewWindow(a.visitDate);
  }).toList(growable: false);
});

