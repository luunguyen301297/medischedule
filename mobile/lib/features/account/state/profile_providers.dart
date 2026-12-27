import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../auth/state/auth_session_notifier.dart';
import '../data/profile_repository.dart';
import '../models/patient_profile_model.dart';

/// Tải hồ sơ bệnh nhân của tài khoản đang đăng nhập (`null` khi là Khách hoặc chưa có hồ sơ `204`).
final myProfileProvider = FutureProvider<PatientProfileModel?>(
  (ref) async {
    final session = ref.watch(authSessionProvider);
    if (!session.isAuthenticated) {
      return null;
    }
    return ref.watch(profileRepositoryProvider).fetchMyProfile();
  },
  retry: (retryCount, error) => null,
);
