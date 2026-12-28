import 'dart:async';

import 'package:flutter/foundation.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../../core/network/api_error.dart';
import '../../../core/network/core_providers.dart';
import '../data/auth_repository.dart';
import '../models/auth_models.dart';

enum AuthSessionStatus { checking, guest, authenticated }

@immutable
class AuthSessionState {
  const AuthSessionState({
    required this.status,
    this.user,
    this.noticeMessage,
    this.isSubmitting = false,
  });

  const AuthSessionState.checking()
      : status = AuthSessionStatus.checking,
        user = null,
        noticeMessage = null,
        isSubmitting = false;

  const AuthSessionState.guest({this.noticeMessage})
      : status = AuthSessionStatus.guest,
        user = null,
        isSubmitting = false;

  const AuthSessionState.authenticated(UserModel this.user)
      : status = AuthSessionStatus.authenticated,
        noticeMessage = null,
        isSubmitting = false;

  static const String staffBlockedMessage =
      'Ứng dụng di động này chỉ dành cho Khách và Bệnh nhân. '
      'Nhân viên phòng khám vui lòng sử dụng hệ thống trên trình duyệt Web.';

  final AuthSessionStatus status;
  final UserModel? user;
  final String? noticeMessage;
  final bool isSubmitting;

  bool get isAuthenticated =>
      status == AuthSessionStatus.authenticated && user != null;

  AuthSessionState copyWith({
    AuthSessionStatus? status,
    UserModel? user,
    String? noticeMessage,
    bool clearNotice = false,
    bool? isSubmitting,
  }) {
    return AuthSessionState(
      status: status ?? this.status,
      user: user ?? this.user,
      noticeMessage: clearNotice ? null : (noticeMessage ?? this.noticeMessage),
      isSubmitting: isSubmitting ?? this.isSubmitting,
    );
  }
}

class AuthSessionNotifier extends Notifier<AuthSessionState> {
  StreamSubscription<void>? _unauthorizedSub;

  @override
  AuthSessionState build() {
    _unauthorizedSub?.cancel();
    final signal = ref.watch(unauthorizedSignalProvider);
    _unauthorizedSub = signal.stream.listen((_) {
      handleUnauthorized();
    });
    ref.onDispose(() {
      _unauthorizedSub?.cancel();
    });

    Future<void>.microtask(restoreSession);
    return const AuthSessionState.checking();
  }

  Future<void> restoreSession() async {
    final storage = ref.read(tokenStorageProvider);
    final token = await storage.readToken();
    if (token == null || token.isEmpty) {
      state = const AuthSessionState.guest();
      return;
    }

    try {
      final me = await ref.read(authRepositoryProvider).fetchMe();
      if (!me.isPatient) {
        await storage.clearToken();
        state = const AuthSessionState.guest(
          noticeMessage: AuthSessionState.staffBlockedMessage,
        );
        return;
      }
      state = AuthSessionState.authenticated(me);
    } catch (err) {
      final apiError = MsApiError.from(err);
      if (apiError.statusCode == 401) {
        await storage.clearToken();
      }
      state = const AuthSessionState.guest();
    }
  }

  Future<bool> signIn({
    required String login,
    required String password,
  }) async {
    final storage = ref.read(tokenStorageProvider);
    final repo = ref.read(authRepositoryProvider);

    state = state.copyWith(isSubmitting: true, clearNotice: true);

    try {
      final tokenRes = await repo.login(login: login, password: password);

      // Chặn ngay luồng 2FA bác sĩ hoặc vai trò khác PATIENT trong payload login
      if (tokenRes.mfaRequired ||
          (tokenRes.user != null && !tokenRes.user!.isPatient)) {
        await storage.clearToken();
        state = const AuthSessionState.guest(
          noticeMessage: AuthSessionState.staffBlockedMessage,
        );
        return false;
      }

      final jwt = tokenRes.accessToken;
      if (jwt == null || jwt.isEmpty) {
        await storage.clearToken();
        state = const AuthSessionState.guest(
          noticeMessage: AuthSessionState.staffBlockedMessage,
        );
        return false;
      }

      await storage.writeToken(jwt);
      final me = await repo.fetchMe();
      if (!me.isPatient) {
        await storage.clearToken();
        state = const AuthSessionState.guest(
          noticeMessage: AuthSessionState.staffBlockedMessage,
        );
        return false;
      }

      state = AuthSessionState.authenticated(me);
      return true;
    } catch (err) {
      await storage.clearToken();
      final apiError = MsApiError.from(err);
      state = AuthSessionState.guest(noticeMessage: apiError.message);
      return false;
    }
  }

  /// Đăng ký tài khoản Bệnh nhân mới (`POST /api/auth/register`).
  /// Trả về `null` nếu tạo tài khoản và thiết lập phiên `PATIENT` thành công;
  /// trả về [MsApiError] nếu có lỗi xác thực dữ liệu (`400`/`409`) để form hiển thị lỗi theo trường.
  Future<MsApiError?> registerPatient({
    required String fullName,
    required String email,
    required String phone,
    required String password,
  }) async {
    final storage = ref.read(tokenStorageProvider);
    final repo = ref.read(authRepositoryProvider);

    state = state.copyWith(isSubmitting: true, clearNotice: true);

    try {
      final tokenRes = await repo.register(
        fullName: fullName,
        email: email,
        phone: phone,
        password: password,
      );

      final jwt = tokenRes.accessToken;
      if (jwt == null || jwt.isEmpty) {
        await storage.clearToken();
        const err = MsApiError(
          message: 'Không nhận được mã phiên đăng nhập sau khi tạo tài khoản.',
        );
        state = AuthSessionState.guest(noticeMessage: err.message);
        return err;
      }

      await storage.writeToken(jwt);
      final me = tokenRes.user ?? await repo.fetchMe();
      if (!me.isPatient) {
        await storage.clearToken();
        state = const AuthSessionState.guest(
          noticeMessage: AuthSessionState.staffBlockedMessage,
        );
        return const MsApiError(message: AuthSessionState.staffBlockedMessage);
      }

      state = AuthSessionState.authenticated(me);
      return null;
    } catch (err) {
      await storage.clearToken();
      final apiError = MsApiError.from(err);
      state = const AuthSessionState.guest();
      return apiError;
    }
  }

  Future<void> refreshMe() async {
    if (!state.isAuthenticated) return;
    try {
      final me = await ref.read(authRepositoryProvider).fetchMe();
      if (me.isPatient) {
        state = AuthSessionState.authenticated(me);
      }
    } catch (_) {
      // Bỏ qua lỗi mạng tạm thời khi đồng bộ nền
    }
  }

  Future<void> signOut() async {
    await ref.read(tokenStorageProvider).clearToken();
    state = const AuthSessionState.guest();
  }

  Future<void> handleUnauthorized() async {
    await ref.read(tokenStorageProvider).clearToken();
    state = const AuthSessionState.guest();
  }

  void clearNotice() {
    state = state.copyWith(clearNotice: true);
  }
}

final authSessionProvider =
    NotifierProvider<AuthSessionNotifier, AuthSessionState>(
  AuthSessionNotifier.new,
);
