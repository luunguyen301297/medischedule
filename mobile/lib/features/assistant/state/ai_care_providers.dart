import 'dart:async';

import 'package:flutter/foundation.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../../core/media/photo_picker_service.dart';
import '../../../core/network/api_error.dart';
import '../../../core/utils/clinic_date_utils.dart';
import '../../appointments/models/appointment_models.dart';
import '../../appointments/state/appointments_providers.dart';
import '../../auth/state/auth_session_notifier.dart';
import '../../booking/data/booking_repository.dart';
import '../data/ai_care_repository.dart';
import '../models/ai_care_models.dart';

/// Tóm tắt hồ sơ & đơn thuốc đang dùng của bệnh nhân đang đăng nhập (`AC-04`, `AC-05`).
final patientCareSummaryProvider =
    FutureProvider<PatientCareSummaryModel?>((ref) async {
  final session = ref.watch(authSessionProvider);
  if (!session.isAuthenticated) return null;
  return ref.watch(aiCareRepositoryProvider).fetchPatientCareSummary();
}, retry: (retryCount, error) => null);

/// Thông tin liên hệ Hotline / Giờ làm việc / Địa chỉ phòng khám (`AC-14`).
final clinicContactProvider = FutureProvider<ClinicContactInfoModel>((ref) {
  return ref.watch(aiCareRepositoryProvider).fetchClinicContact();
}, retry: (retryCount, error) => null);

/// Sinh lời hỏi thăm chủ động từ Hồ sơ & Đơn thuốc thực tế của bệnh nhân (`AC-04`, `AC-05`).
final proactiveCarePromptProvider = Provider<ProactiveCarePromptModel>((ref) {
  final summary = ref.watch(patientCareSummaryProvider).asData?.value;

  if (summary != null && summary.hasActiveMedication) {
    final drugs = summary.activeDrugNames.join(', ');
    final diagPart = (summary.latestDiagnosis != null &&
            summary.latestDiagnosis!.trim().isNotEmpty)
        ? ' trong đợt điều trị ${summary.latestDiagnosis!.trim()}'
        : '';
    return ProactiveCarePromptModel(
      badgeLabel: 'Đồng hành sau điều trị',
      greetingQuestion:
          'Gần đây bạn đang dùng thuốc $drugs$diagPart. '
          'Hôm nay bạn cảm thấy cơ thể thế nào sau khi uống thuốc?',
      quickChips: <String>[
        'Sau khi uống $drugs tôi thấy đỡ nhiều rồi, cần lưu ý gì tiếp?',
        'Tôi vẫn còn triệu chứng hoặc thấy hơi khó chịu sau khi uống thuốc',
        'Nhắc giúp tôi lưu ý khi dùng thuốc và dấu hiệu cần tái khám sớm',
      ],
      autoEnablePatientContext: true,
    );
  }

  if (summary != null && summary.abnormalLabName != null) {
    final lab = summary.abnormalLabName!;
    return ProactiveCarePromptModel(
      badgeLabel: 'Theo dõi kết quả xét nghiệm',
      greetingQuestion:
          'Bạn có kết quả xét nghiệm "$lab" gần đây có chỉ số cần lưu ý. '
          'Bạn có muốn Trợ lý AI giải thích ý nghĩa và gợi ý hướng chăm sóc không?',
      quickChips: <String>[
        'Giải thích giúp tôi kết quả xét nghiệm $lab gần đây',
        'Tôi nên ăn uống và sinh hoạt thế nào với kết quả này?',
        'Đặt lịch khám tư vấn lại với bác sĩ',
      ],
      autoEnablePatientContext: true,
    );
  }

  if (summary != null &&
      summary.latestDiagnosis != null &&
      summary.latestDiagnosis!.trim().isNotEmpty) {
    final diag = summary.latestDiagnosis!.trim();
    final visitPart = summary.latestVisitDate != null
        ? ' (khám ngày ${ClinicDateUtils.formatDmy(summary.latestVisitDate)})'
        : '';
    return ProactiveCarePromptModel(
      badgeLabel: 'Chăm sóc sau lượt khám',
      greetingQuestion:
          'Sau đợt khám "$diag"$visitPart, tình trạng sức khỏe hiện tại của bạn tiến triển ra sao?',
      quickChips: <String>[
        'Tình trạng "$diag" của tôi nay đã ổn định hơn',
        'Tôi muốn đặt lịch tái khám với bác sĩ đã khám cho tôi',
        'Tôi có triệu chứng mới muốn hỏi thêm',
      ],
      autoEnablePatientContext: true,
    );
  }

  return const ProactiveCarePromptModel(
    badgeLabel: 'Trợ lý AI & Chăm sóc sức khỏe',
    greetingQuestion:
        'Tôi là Trợ lý AI riêng của bạn tại MediSchedule. '
        'Hãy chia sẻ vấn đề sức khỏe, hỏi lịch bác sĩ đang trực hoặc nhờ tôi đặt lịch khám giúp bạn.',
    quickChips: <String>[
      'Hôm nay có bác sĩ nào đang trực tại phòng khám?',
      'Tôi bị sốt, đau họng 2 ngày nay nên khám bác sĩ nào?',
      'Đặt giúp tôi lịch khám kiểm tra sức khỏe tổng quát',
    ],
    autoEnablePatientContext: false,
  );
});

/// Một lượt tin nhắn hiển thị trong khung Chat Trợ lý AI (`/ai-chat`).
@immutable
class AiChatTurn {
  const AiChatTurn({
    required this.id,
    required this.isUser,
    required this.content,
    required this.timeLabel,
    this.photoPreview,
    this.imageBase64,
    this.specialty,
    this.emergency = false,
    this.doctors = const <AiSuggestedDoctorModel>[],
    this.bookingDraft,
    this.bookedPass,
    this.bookingDismissed = false,
  });

  final String id;
  final bool isUser;
  final String content;
  final String timeLabel;
  final Uint8List? photoPreview;
  final String? imageBase64;
  final String? specialty;
  final bool emergency;
  final List<AiSuggestedDoctorModel> doctors;
  final AiBookingDraftModel? bookingDraft;
  final QrPassData? bookedPass;
  final bool bookingDismissed;

  AiChatTurn copyWith({
    String? content,
    String? specialty,
    bool? emergency,
    List<AiSuggestedDoctorModel>? doctors,
    AiBookingDraftModel? bookingDraft,
    QrPassData? bookedPass,
    bool? bookingDismissed,
  }) {
    return AiChatTurn(
      id: id,
      isUser: isUser,
      content: content ?? this.content,
      timeLabel: timeLabel,
      photoPreview: photoPreview,
      imageBase64: imageBase64,
      specialty: specialty ?? this.specialty,
      emergency: emergency ?? this.emergency,
      doctors: doctors ?? this.doctors,
      bookingDraft: bookingDraft ?? this.bookingDraft,
      bookedPass: bookedPass ?? this.bookedPass,
      bookingDismissed: bookingDismissed ?? this.bookingDismissed,
    );
  }
}

@immutable
class AiChatState {
  const AiChatState({
    this.turns = const <AiChatTurn>[],
    this.isStreaming = false,
    this.streamingText = '',
    this.errorMessage,
    this.usePatientContext = true,
    this.pendingPhoto,
    this.isConfirmingBooking = false,
  });

  final List<AiChatTurn> turns;
  final bool isStreaming;
  final String streamingText;
  final String? errorMessage;
  final bool usePatientContext;
  final PickedPhotoData? pendingPhoto;
  final bool isConfirmingBooking;

  AiChatState copyWith({
    List<AiChatTurn>? turns,
    bool? isStreaming,
    String? streamingText,
    String? errorMessage,
    bool clearError = false,
    bool? usePatientContext,
    PickedPhotoData? pendingPhoto,
    bool clearPendingPhoto = false,
    bool? isConfirmingBooking,
  }) {
    return AiChatState(
      turns: turns ?? this.turns,
      isStreaming: isStreaming ?? this.isStreaming,
      streamingText: streamingText ?? this.streamingText,
      errorMessage: clearError ? null : (errorMessage ?? this.errorMessage),
      usePatientContext: usePatientContext ?? this.usePatientContext,
      pendingPhoto:
          clearPendingPhoto ? null : (pendingPhoto ?? this.pendingPhoto),
      isConfirmingBooking: isConfirmingBooking ?? this.isConfirmingBooking,
    );
  }
}

class AiChatNotifier extends Notifier<AiChatState> {
  StreamSubscription<AiStreamChunk>? _streamSub;
  int _seq = 0;

  @override
  AiChatState build() {
    ref.watch(authSessionProvider.select((s) => s.user?.id));
    ref.onDispose(() {
      _streamSub?.cancel();
    });
    return const AiChatState();
  }

  String _nowHhMm() {
    final now = ClinicDateUtils.nowInClinic();
    final h = now.hour.toString().padLeft(2, '0');
    final m = now.minute.toString().padLeft(2, '0');
    return '$h:$m';
  }

  void setPendingPhoto(PickedPhotoData? photo) {
    if (photo == null) {
      state = state.copyWith(clearPendingPhoto: true);
    } else {
      state = state.copyWith(pendingPhoto: photo, clearError: true);
    }
  }

  void setUsePatientContext(bool enabled) {
    state = state.copyWith(usePatientContext: enabled);
  }

  /// Thu hồi quyền dùng hồ sơ bệnh án và xóa sạch hội thoại hiện tại (`AC-06`).
  Future<void> revokeContextAndReset() async {
    final sub = _streamSub;
    _streamSub = null;
    state = const AiChatState(usePatientContext: false);
    await sub?.cancel();
  }

  Future<void> resetConversation() async {
    final sub = _streamSub;
    _streamSub = null;
    state = AiChatState(usePatientContext: state.usePatientContext);
    await sub?.cancel();
  }

  Future<void> stopStreaming() async {
    if (!state.isStreaming) return;
    await _streamSub?.cancel();
    _streamSub = null;
    final partial = state.streamingText.trim();
    final updatedTurns = List<AiChatTurn>.from(state.turns);
    if (partial.isNotEmpty) {
      updatedTurns.add(
        AiChatTurn(
          id: 'ai-${++_seq}',
          isUser: false,
          content: '$partial\n\n(Đã dừng trả lời)',
          timeLabel: _nowHhMm(),
        ),
      );
    }
    state = state.copyWith(
      turns: updatedTurns,
      isStreaming: false,
      streamingText: '',
    );
  }

  Future<void> sendMessage(
    String rawText, {
    bool? forcePatientContext,
  }) async {
    if (state.isStreaming) return;
    final photo = state.pendingPhoto;
    final trimmed = rawText.trim();
    final effectiveText = trimmed.isNotEmpty
        ? trimmed
        : (photo != null ? 'Nhờ trợ lý xem giúp vùng da trong ảnh này.' : '');
    if (effectiveText.isEmpty) return;

    final useCtx = forcePatientContext ?? state.usePatientContext;

    final userTurn = AiChatTurn(
      id: 'u-${++_seq}',
      isUser: true,
      content: effectiveText,
      timeLabel: _nowHhMm(),
      photoPreview: photo?.previewBytes,
      imageBase64: photo?.base64Data,
    );

    final nextTurns = <AiChatTurn>[...state.turns, userTurn];
    state = state.copyWith(
      turns: nextTurns,
      isStreaming: true,
      streamingText: '',
      clearError: true,
      clearPendingPhoto: true,
      usePatientContext: useCtx,
    );

    await _runStreamForCurrentTurns();
  }

  Future<void> retryLast() async {
    if (state.isStreaming || state.turns.isEmpty) return;
    if (!state.turns.last.isUser) return;
    state = state.copyWith(
      isStreaming: true,
      streamingText: '',
      clearError: true,
    );
    await _runStreamForCurrentTurns();
  }

  Future<void> _runStreamForCurrentTurns() async {
    final prevSub = _streamSub;
    _streamSub = null;
    await prevSub?.cancel();
    if (!ref.mounted) return;
    final history = state.turns
        .map(
          (t) => AiHistoryMessage(
            role: t.isUser ? 'user' : 'assistant',
            content: t.content,
          ),
        )
        .toList(growable: false);
    final lastImage = state.turns.isNotEmpty ? state.turns.last.imageBase64 : null;

    final completer = Completer<void>();
    var accumulated = '';
    AiChatReplyModel? doneReply;

    try {
      _streamSub = ref
          .read(aiCareRepositoryProvider)
          .streamChat(
            messages: history,
            usePatientContext: state.usePatientContext,
            imageBase64: lastImage,
          )
          .listen(
        (chunk) {
          if (!ref.mounted) return;
          if (chunk.deltaText != null) {
            accumulated += chunk.deltaText!;
            state = state.copyWith(streamingText: accumulated);
          } else if (chunk.finalReply != null) {
            doneReply = chunk.finalReply;
          }
        },
        onError: (Object err) {
          _streamSub = null;
          if (ref.mounted) {
            final apiErr = MsApiError.from(err);
            state = state.copyWith(
              isStreaming: false,
              streamingText: '',
              errorMessage: apiErr.message,
            );
          }
          if (!completer.isCompleted) completer.complete();
        },
        onDone: () {
          _streamSub = null;
          if (ref.mounted) {
            final reply = doneReply;
            final finalText = (reply != null && reply.reply.trim().isNotEmpty)
                ? reply.reply.trim()
                : accumulated.trim();

            if (finalText.isNotEmpty || reply != null) {
              final aiTurn = AiChatTurn(
                id: 'ai-${++_seq}',
                isUser: false,
                content: finalText.isNotEmpty
                    ? finalText
                    : 'Tôi đã ghi nhận thông tin. Mời bạn kiểm tra gợi ý bên dưới.',
                timeLabel: _nowHhMm(),
                specialty: reply?.specialty,
                emergency: reply?.emergency ?? false,
                doctors: reply?.doctors ?? const <AiSuggestedDoctorModel>[],
                bookingDraft: reply?.booking,
              );
              state = state.copyWith(
                turns: <AiChatTurn>[...state.turns, aiTurn],
                isStreaming: false,
                streamingText: '',
              );
            } else if (state.errorMessage == null) {
              state = state.copyWith(
                isStreaming: false,
                streamingText: '',
                errorMessage:
                    'Trợ lý AI chưa phản hồi được lúc này. Bạn có thể thử lại hoặc chuyển sang Chat với Nhân viên CSKH.',
              );
            }
          }
          if (!completer.isCompleted) completer.complete();
        },
        cancelOnError: true,
      );
    } catch (err) {
      _streamSub = null;
      if (ref.mounted) {
        final apiErr = MsApiError.from(err);
        state = state.copyWith(
          isStreaming: false,
          streamingText: '',
          errorMessage: apiErr.message,
        );
      }
      if (!completer.isCompleted) completer.complete();
    }

    return completer.future;
  }

  void dismissBookingDraft(String turnId) {
    state = state.copyWith(
      turns: state.turns
          .map((t) => t.id == turnId ? t.copyWith(bookingDismissed: true) : t)
          .toList(growable: false),
    );
  }

  /// Xác nhận đặt lịch 1 chạm ngay từ thẻ `BookingDraft` trong khung chat AI (`AC-09`).
  Future<QrPassData?> confirmBookingDraft({
    required String turnId,
    required AiBookingDraftModel draft,
    String? symptomsNote,
  }) async {
    if (state.isConfirmingBooking) return null;
    state = state.copyWith(isConfirmingBooking: true, clearError: true);

    try {
      final result =
          await ref.read(bookingRepositoryProvider).createPatientBooking(
                date: draft.date,
                workShiftId: draft.workShiftId,
                specialtyId: draft.specialtyId,
                doctorUserId: draft.doctorUserId,
                symptoms: symptomsNote,
              );
      final pass = QrPassData.fromBookingResult(result);
      ref.read(appointmentReminderProvider.notifier).scheduleForPass(pass);
      ref.invalidate(myAppointmentsProvider);

      // Mở đầu bằng "Đã đặt lịch thành công" khớp BOOKED_PREFIX trên AiChatService
      final confirmTurn = AiChatTurn(
        id: 'ai-${++_seq}',
        isUser: false,
        content:
            'Đã đặt lịch thành công. Mã lịch ${result.bookingCode} — '
            '${ClinicDateUtils.formatFullDate(result.visitDate)}'
            '${result.workShiftName != null ? ", buổi ${result.workShiftName}" : ""}'
            '${result.doctorName != null ? ", ${result.doctorName}" : ""}.',
        timeLabel: _nowHhMm(),
        bookedPass: pass,
      );

      final updated = state.turns
          .map((t) => t.id == turnId ? t.copyWith(bookingDismissed: true) : t)
          .toList();
      updated.add(confirmTurn);

      state = state.copyWith(
        turns: updated,
        isConfirmingBooking: false,
      );
      return pass;
    } catch (err) {
      state = state.copyWith(
        isConfirmingBooking: false,
        errorMessage: MsApiError.from(err).message,
      );
      return null;
    }
  }
}

final aiChatProvider = NotifierProvider<AiChatNotifier, AiChatState>(
  AiChatNotifier.new,
);

