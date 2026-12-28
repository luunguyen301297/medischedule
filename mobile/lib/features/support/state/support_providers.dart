import 'dart:async';

import 'package:flutter/foundation.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../../core/network/api_error.dart';
import '../../auth/state/auth_session_notifier.dart';
import '../data/support_repository.dart';
import '../models/support_models.dart';

/// Tải tóm tắt hội thoại CSKH cho màn hình Home (`customerUnread` badge — `AC-10`).
final supportOverviewProvider = FutureProvider<SupportThreadModel?>((ref) async {
  final session = ref.watch(authSessionProvider);
  if (!session.isAuthenticated) return null;
  return ref.watch(supportRepositoryProvider).fetchThread();
}, retry: (retryCount, error) => null);

@immutable
class SupportChatState {
  const SupportChatState({
    this.isLoading = true,
    this.isSending = false,
    this.isConnectedRealtime = false,
    this.conversation,
    this.messages = const <SupportMessageModel>[],
    this.errorMessage,
  });

  final bool isLoading;
  final bool isSending;
  final bool isConnectedRealtime;
  final SupportConversationInfo? conversation;
  final List<SupportMessageModel> messages;
  final String? errorMessage;

  SupportChatState copyWith({
    bool? isLoading,
    bool? isSending,
    bool? isConnectedRealtime,
    SupportConversationInfo? conversation,
    List<SupportMessageModel>? messages,
    String? errorMessage,
    bool clearError = false,
  }) {
    return SupportChatState(
      isLoading: isLoading ?? this.isLoading,
      isSending: isSending ?? this.isSending,
      isConnectedRealtime: isConnectedRealtime ?? this.isConnectedRealtime,
      conversation: conversation ?? this.conversation,
      messages: messages ?? this.messages,
      errorMessage: clearError ? null : (errorMessage ?? this.errorMessage),
    );
  }
}

class SupportChatNotifier extends Notifier<SupportChatState> {
  StreamSubscription<SupportMessageModel>? _sseSub;

  @override
  SupportChatState build() {
    ref.watch(authSessionProvider.select((s) => s.user?.id));
    ref.onDispose(() {
      _sseSub?.cancel();
      _sseSub = null;
    });
    return const SupportChatState();
  }

  Future<void> openAndConnect() async {
    final session = ref.read(authSessionProvider);
    if (!session.isAuthenticated) return;

    state = state.copyWith(isLoading: true, clearError: true);
    try {
      final repo = ref.read(supportRepositoryProvider);
      final thread = await repo.fetchThread();
      if (!ref.mounted) return;
      state = state.copyWith(
        isLoading: false,
        conversation: thread.conversation,
        messages: thread.messages,
      );

      if (thread.unreadCount > 0) {
        unawaited(
          repo.markRead().then((_) {
            if (ref.mounted) {
              ref.invalidate(supportOverviewProvider);
            }
          }).catchError((_) {}),
        );
      }

      _startSse(repo);
    } catch (err) {
      if (!ref.mounted) return;
      state = state.copyWith(
        isLoading: false,
        errorMessage: MsApiError.from(err).message,
      );
    }
  }

  void _startSse(SupportRepository repo) {
    _sseSub?.cancel();
    _sseSub = repo.subscribeRealtimeMessages().listen(
      (incoming) {
        if (!ref.mounted) return;
        final exists = state.messages.any((m) => m.id == incoming.id);
        if (!exists) {
          state = state.copyWith(
            isConnectedRealtime: true,
            messages: <SupportMessageModel>[...state.messages, incoming],
          );
        }
        if (!incoming.isFromCustomer) {
          unawaited(repo.markRead().catchError((_) {}));
        }
        ref.invalidate(supportOverviewProvider);
      },
      onError: (_) {
        if (!ref.mounted) return;
        state = state.copyWith(isConnectedRealtime: false);
      },
      onDone: () {
        if (!ref.mounted) return;
        state = state.copyWith(isConnectedRealtime: false);
      },
    );
    state = state.copyWith(isConnectedRealtime: true);
  }

  Future<void> disconnectStream() async {
    final sub = _sseSub;
    _sseSub = null;
    await sub?.cancel();
    if (!ref.mounted) return;
    state = state.copyWith(isConnectedRealtime: false);
  }

  Future<bool> send(String rawText) async {
    final text = rawText.trim();
    if (text.isEmpty || state.isSending) return false;

    state = state.copyWith(isSending: true, clearError: true);
    try {
      final msg =
          await ref.read(supportRepositoryProvider).sendMessage(text);
      final exists = state.messages.any((m) => m.id == msg.id);
      final nextMessages = exists
          ? state.messages
          : <SupportMessageModel>[...state.messages, msg];
      state = state.copyWith(
        isSending: false,
        messages: nextMessages,
      );
      ref.invalidate(supportOverviewProvider);
      return true;
    } catch (err) {
      state = state.copyWith(
        isSending: false,
        errorMessage: MsApiError.from(err).message,
      );
      return false;
    }
  }
}

final supportChatProvider =
    NotifierProvider<SupportChatNotifier, SupportChatState>(
  SupportChatNotifier.new,
);

