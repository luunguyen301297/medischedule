import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';

import '../../../core/media/photo_picker_service.dart';
import '../../../core/network/api_error.dart';
import '../../../core/theme/ms_palette.dart';
import '../../../core/theme/ms_theme.dart';
import '../../../core/utils/clinic_date_utils.dart';
import '../../../shared/widgets/ms_widgets.dart';
import '../../appointments/presentation/qr_pass_sheet.dart';
import '../models/ai_care_models.dart';
import '../state/ai_care_providers.dart';

/// Màn hình Chat Trợ lý AI Y tế thời gian thực (`SSE`, `usePatientContext`, Ảnh da, Đặt lịch 1 chạm & Chuyển tiếp CSKH — `AC-06`..`AC-10`).
class AiChatScreen extends ConsumerStatefulWidget {
  const AiChatScreen({
    super.key,
    this.initialPrompt = '',
    this.autoSend = false,
    this.enablePatientContext = true,
  });

  final String initialPrompt;
  final bool autoSend;
  final bool enablePatientContext;

  @override
  ConsumerState<AiChatScreen> createState() => _AiChatScreenState();
}

class _AiChatScreenState extends ConsumerState<AiChatScreen> {
  late final TextEditingController _messageController;
  final ScrollController _scrollController = ScrollController();
  int _lastTurnCount = 0;
  int _lastStreamLength = 0;

  @override
  void initState() {
    super.initState();
    _messageController = TextEditingController(
      text: widget.autoSend ? '' : widget.initialPrompt,
    );
    WidgetsBinding.instance.addPostFrameCallback((_) {
      final notifier = ref.read(aiChatProvider.notifier);
      notifier.setUsePatientContext(widget.enablePatientContext);
      if (widget.autoSend && widget.initialPrompt.trim().isNotEmpty) {
        notifier.sendMessage(
          widget.initialPrompt.trim(),
          forcePatientContext: widget.enablePatientContext,
        );
      }
    });
  }

  @override
  void dispose() {
    _messageController.dispose();
    _scrollController.dispose();
    super.dispose();
  }

  void _scrollToBottom() {
    WidgetsBinding.instance.addPostFrameCallback((_) {
      if (_scrollController.hasClients) {
        _scrollController.animateTo(
          _scrollController.position.maxScrollExtent,
          duration: const Duration(milliseconds: 220),
          curve: Curves.easeOut,
        );
      }
    });
  }

  Future<void> _pickPhoto() async {
    try {
      final photo = await ref.read(photoPickerProvider).pickSkinPhoto();
      if (!mounted) return;
      if (photo != null) {
        ref.read(aiChatProvider.notifier).setPendingPhoto(photo);
      } else {
        ScaffoldMessenger.of(context)
          ..hideCurrentSnackBar()
          ..showSnackBar(
            const SnackBar(
              content: Text('Chưa chọn ảnh đính kèm.'),
            ),
          );
      }
    } catch (err) {
      if (!mounted) return;
      ScaffoldMessenger.of(context)
        ..hideCurrentSnackBar()
        ..showSnackBar(
          SnackBar(content: Text(MsApiError.from(err).message)),
        );
    }
  }

  Future<void> _send([String? preset]) async {
    final text = (preset ?? _messageController.text).trim();
    final hasPhoto = ref.read(aiChatProvider).pendingPhoto != null;
    if (text.isEmpty && !hasPhoto) return;
    if (preset == null) {
      _messageController.clear();
    }
    await ref.read(aiChatProvider.notifier).sendMessage(text);
    if (mounted) _scrollToBottom();
  }

  void _handoffToHumanSupport([String? contextDraft]) {
    final uri = Uri(
      path: '/support-chat',
      queryParameters: (contextDraft != null && contextDraft.trim().isNotEmpty)
          ? <String, String>{'draft': contextDraft.trim()}
          : null,
    );
    context.push(uri.toString());
  }

  @override
  Widget build(BuildContext context) {
    final chatState = ref.watch(aiChatProvider);
    final proactive = ref.watch(proactiveCarePromptProvider);
    final textTheme = Theme.of(context).textTheme;

    if (chatState.turns.length != _lastTurnCount ||
        chatState.streamingText.length != _lastStreamLength) {
      _lastTurnCount = chatState.turns.length;
      _lastStreamLength = chatState.streamingText.length;
      _scrollToBottom();
    }

    return Scaffold(
      backgroundColor: MsPalette.chatWall,
      appBar: AppBar(
        leading: IconButton(
          tooltip: 'Quay lại',
          constraints: const BoxConstraints(
            minWidth: MsTheme.minTouchSize,
            minHeight: MsTheme.minTouchSize,
          ),
          onPressed: () {
            if (context.canPop()) {
              context.pop();
            } else {
              context.go('/assistant');
            }
          },
          icon: const Icon(Icons.arrow_back_rounded),
        ),
        titleSpacing: 0,
        title: Row(
          children: [
            const CircleAvatar(
              radius: 19,
              backgroundColor: MsPalette.primaryTint,
              child: Icon(
                Icons.auto_awesome,
                color: MsPalette.primary,
                size: 20,
              ),
            ),
            const SizedBox(width: 10),
            Expanded(
              child: Column(
                crossAxisAlignment: CrossAxisAlignment.start,
                children: [
                  Text(
                    'Trợ lý AI Cá nhân',
                    maxLines: 1,
                    overflow: TextOverflow.ellipsis,
                    style: textTheme.titleSmall?.copyWith(
                      color: MsPalette.primary,
                      fontWeight: FontWeight.w700,
                    ),
                  ),
                  Text(
                    chatState.isStreaming
                        ? 'Đang phân tích & trả lời...'
                        : 'Sẵn sàng hỗ trợ sức khỏe',
                    maxLines: 1,
                    overflow: TextOverflow.ellipsis,
                    style: textTheme.bodySmall,
                  ),
                ],
              ),
            ),
          ],
        ),
        actions: [
          TextButton.icon(
            onPressed: () => _handoffToHumanSupport(),
            icon: const Icon(Icons.support_agent_rounded, size: 18),
            label: const Text('CSKH'),
          ),
          IconButton(
            tooltip: 'Cuộc trò chuyện mới',
            constraints: const BoxConstraints(
              minWidth: MsTheme.minTouchSize,
              minHeight: MsTheme.minTouchSize,
            ),
            onPressed: chatState.isStreaming
                ? null
                : () => ref.read(aiChatProvider.notifier).resetConversation(),
            icon: const Icon(Icons.add_comment_outlined),
          ),
        ],
      ),
      body: SafeArea(
        top: false,
        child: Column(
          children: [
            _buildPatientContextConsentBar(context, chatState),
            Expanded(
              child: ListView(
                controller: _scrollController,
                padding: const EdgeInsets.fromLTRB(16, 16, 16, 16),
                children: [
                  if (chatState.turns.isEmpty && !chatState.isStreaming)
                    _buildProactiveIntroCard(context, proactive),
                  for (final turn in chatState.turns) ...[
                    _buildTurnBubble(context, turn, chatState),
                    const SizedBox(height: 14),
                  ],
                  if (chatState.isStreaming)
                    _buildStreamingBubble(context, chatState.streamingText),
                  if (chatState.errorMessage != null &&
                      chatState.errorMessage!.isNotEmpty)
                    _buildErrorRecoveryCard(context, chatState.errorMessage!),
                ],
              ),
            ),
            if (chatState.pendingPhoto != null)
              _buildPendingPhotoPreview(context, chatState.pendingPhoto!),
            _buildComposer(context, chatState),
          ],
        ),
      ),
    );
  }

  Widget _buildPatientContextConsentBar(
    BuildContext context,
    AiChatState chatState,
  ) {
    final textTheme = Theme.of(context).textTheme;
    return Container(
      padding: const EdgeInsets.symmetric(horizontal: 14, vertical: 8),
      decoration: const BoxDecoration(
        color: MsPalette.surface,
        border: Border(bottom: BorderSide(color: MsPalette.border)),
      ),
      child: Row(
        children: [
          Icon(
            chatState.usePatientContext
                ? Icons.assignment_turned_in_outlined
                : Icons.privacy_tip_outlined,
            size: 18,
            color: chatState.usePatientContext
                ? MsPalette.primary
                : MsPalette.inkSoft,
          ),
          const SizedBox(width: 8),
          Expanded(
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                Text(
                  chatState.usePatientContext
                      ? 'Đang cá nhân hóa theo hồ sơ bệnh án của bạn'
                      : 'Chế độ hỏi chung (không đọc hồ sơ bệnh án)',
                  style: textTheme.labelMedium?.copyWith(
                    color: MsPalette.ink,
                    fontWeight: FontWeight.w600,
                  ),
                ),
                if (chatState.usePatientContext &&
                    chatState.turns.isNotEmpty)
                  Align(
                    alignment: Alignment.centerLeft,
                    child: TextButton(
                      style: TextButton.styleFrom(
                        padding: const EdgeInsets.symmetric(
                          horizontal: 0,
                          vertical: 4,
                        ),
                        minimumSize: const Size(0, 36),
                        tapTargetSize: MaterialTapTargetSize.shrinkWrap,
                      ),
                      onPressed: chatState.isStreaming
                          ? null
                          : () => ref
                              .read(aiChatProvider.notifier)
                              .revokeContextAndReset(),
                      child: Text(
                        'Ngừng dùng hồ sơ & xóa hội thoại',
                        style: textTheme.bodySmall?.copyWith(
                          color: MsPalette.primary,
                          decoration: TextDecoration.underline,
                        ),
                      ),
                    ),
                  ),
              ],
            ),
          ),
          Switch.adaptive(
            value: chatState.usePatientContext,
            activeTrackColor: MsPalette.primary,
            onChanged: chatState.isStreaming
                ? null
                : (v) => ref
                    .read(aiChatProvider.notifier)
                    .setUsePatientContext(v),
          ),
        ],
      ),
    );
  }

  Widget _buildProactiveIntroCard(
    BuildContext context,
    ProactiveCarePromptModel proactive,
  ) {
    final textTheme = Theme.of(context).textTheme;
    return MsFlatCard(
      backgroundColor: MsPalette.surface,
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          MsStatusBadge(
            label: proactive.badgeLabel,
            tone: MsStatusTone.info,
            icon: Icons.favorite_border_rounded,
          ),
          const SizedBox(height: 10),
          Text(
            proactive.greetingQuestion,
            style: textTheme.bodyLarge?.copyWith(
              fontWeight: FontWeight.w600,
              height: 1.45,
            ),
          ),
          const SizedBox(height: 12),
          for (final chip in proactive.quickChips) ...[
            Padding(
              padding: const EdgeInsets.only(bottom: 8),
              child: MsFlatCard(
                padding:
                    const EdgeInsets.symmetric(horizontal: 12, vertical: 11),
                backgroundColor: MsPalette.primarySoft,
                borderColor: MsPalette.border,
                onTap: () => _send(chip),
                child: Row(
                  children: [
                    const Icon(
                      Icons.chat_bubble_outline_rounded,
                      size: 18,
                      color: MsPalette.primary,
                    ),
                    const SizedBox(width: 10),
                    Expanded(
                      child: Text(
                        chip,
                        style: textTheme.bodyMedium?.copyWith(
                          color: MsPalette.ink,
                          fontWeight: FontWeight.w500,
                        ),
                      ),
                    ),
                    const Icon(
                      Icons.arrow_forward_ios_rounded,
                      size: 14,
                      color: MsPalette.primary,
                    ),
                  ],
                ),
              ),
            ),
          ],
          const SizedBox(height: 4),
          Text(
            'Lưu ý: Trợ lý AI chỉ tư vấn tham khảo, không thay thế chẩn đoán của bác sĩ. Khi có dấu hiệu cấp cứu, gọi ngay 115.',
            style: textTheme.bodySmall,
          ),
        ],
      ),
    );
  }

  Widget _buildTurnBubble(
    BuildContext context,
    AiChatTurn turn,
    AiChatState chatState,
  ) {
    final textTheme = Theme.of(context).textTheme;

    if (turn.isUser) {
      return Align(
        alignment: Alignment.centerRight,
        child: ConstrainedBox(
          constraints: const BoxConstraints(maxWidth: 315),
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.end,
            children: [
              Container(
                padding:
                    const EdgeInsets.symmetric(horizontal: 15, vertical: 12),
                decoration: const BoxDecoration(
                  color: MsPalette.primary,
                  borderRadius: BorderRadius.only(
                    topLeft: Radius.circular(18),
                    topRight: Radius.circular(18),
                    bottomLeft: Radius.circular(18),
                    bottomRight: Radius.circular(4),
                  ),
                ),
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    if (turn.photoPreview != null) ...[
                      ClipRRect(
                        borderRadius: BorderRadius.circular(10),
                        child: Image.memory(
                          turn.photoPreview!,
                          height: 140,
                          width: 210,
                          fit: BoxFit.cover,
                        ),
                      ),
                      const SizedBox(height: 8),
                    ],
                    Text(
                      turn.content,
                      style: textTheme.bodyMedium?.copyWith(
                        color: MsPalette.onPrimary,
                        height: 1.45,
                      ),
                    ),
                  ],
                ),
              ),
              const SizedBox(height: 4),
              Text(turn.timeLabel, style: textTheme.labelSmall),
            ],
          ),
        ),
      );
    }

    return Row(
      crossAxisAlignment: CrossAxisAlignment.start,
      children: [
        const CircleAvatar(
          radius: 17,
          backgroundColor: MsPalette.primary,
          child: Icon(
            Icons.auto_awesome,
            color: MsPalette.onPrimary,
            size: 17,
          ),
        ),
        const SizedBox(width: 9),
        Expanded(
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              Container(
                padding: const EdgeInsets.all(14),
                decoration: BoxDecoration(
                  color: MsPalette.surface,
                  borderRadius: const BorderRadius.only(
                    topLeft: Radius.circular(4),
                    topRight: Radius.circular(18),
                    bottomLeft: Radius.circular(18),
                    bottomRight: Radius.circular(18),
                  ),
                  border: Border.all(color: MsPalette.border),
                ),
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    if (turn.emergency) ...[
                      MsFlatCard(
                        borderColor: MsPalette.error,
                        backgroundColor: MsPalette.errorSoft,
                        padding: const EdgeInsets.all(12),
                        child: Row(
                          crossAxisAlignment: CrossAxisAlignment.start,
                          children: [
                            const Icon(
                              Icons.emergency_outlined,
                              color: MsPalette.error,
                            ),
                            const SizedBox(width: 8),
                            Expanded(
                              child: Text(
                                'Dấu hiệu cần cấp cứu y tế ngay! Vui lòng gọi 115 hoặc đến cơ sở y tế gần nhất.',
                                style: textTheme.titleSmall?.copyWith(
                                  color: MsPalette.error,
                                  fontWeight: FontWeight.w700,
                                ),
                              ),
                            ),
                          ],
                        ),
                      ),
                      const SizedBox(height: 10),
                    ],
                    Text(
                      turn.content,
                      style: textTheme.bodyMedium?.copyWith(
                        color: MsPalette.ink,
                        height: 1.5,
                      ),
                    ),
                    if (turn.doctors.isNotEmpty) ...[
                      const SizedBox(height: 12),
                      for (final doc in turn.doctors)
                        Padding(
                          padding: const EdgeInsets.only(bottom: 8),
                          child: _buildSuggestedDoctorCard(context, doc),
                        ),
                    ],
                    if (turn.bookingDraft != null &&
                        !turn.bookingDismissed) ...[
                      const SizedBox(height: 12),
                      _buildBookingDraftCard(
                        context,
                        turn.id,
                        turn.bookingDraft!,
                        chatState.isConfirmingBooking,
                      ),
                    ],
                    if (turn.bookedPass != null) ...[
                      const SizedBox(height: 12),
                      MsButton(
                        label: 'Mở Mã QR Check-in (${turn.bookedPass!.bookingCode})',
                        icon: Icons.qr_code_2_rounded,
                        fullWidth: true,
                        onPressed: () =>
                            showQrPassSheet(context, turn.bookedPass!),
                      ),
                    ],
                    const SizedBox(height: 10),
                    InkWell(
                      onTap: () => _handoffToHumanSupport(),
                      child: Padding(
                        padding: const EdgeInsets.symmetric(vertical: 4),
                        child: Text(
                          'Cần nhân viên hỗ trợ thủ tục? Nhắn Nhân viên CSKH ›',
                          style: textTheme.labelMedium?.copyWith(
                            color: MsPalette.primary,
                          ),
                        ),
                      ),
                    ),
                  ],
                ),
              ),
              const SizedBox(height: 4),
              Padding(
                padding: const EdgeInsets.only(left: 4),
                child: Text(turn.timeLabel, style: textTheme.labelSmall),
              ),
            ],
          ),
        ),
      ],
    );
  }

  Widget _buildSuggestedDoctorCard(
    BuildContext context,
    AiSuggestedDoctorModel doc,
  ) {
    final textTheme = Theme.of(context).textTheme;
    return MsFlatCard(
      backgroundColor: MsPalette.primarySoft,
      padding: const EdgeInsets.all(12),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Wrap(
            spacing: 8,
            runSpacing: 4,
            crossAxisAlignment: WrapCrossAlignment.center,
            children: [
              Text(doc.fullName, style: textTheme.titleSmall),
              if (doc.lastVisit != null)
                const MsStatusBadge(
                  label: 'Đã từng khám cho bạn',
                  tone: MsStatusTone.success,
                ),
            ],
          ),
          if (doc.specialtyName != null) ...[
            const SizedBox(height: 2),
            Text(doc.specialtyName!, style: textTheme.bodySmall),
          ],
          if (doc.date != null && doc.shiftName != null) ...[
            const SizedBox(height: 4),
            Text(
              'Ca gần nhất: ${ClinicDateUtils.formatDmy(doc.date)} · Buổi ${doc.shiftName}',
              style: textTheme.bodySmall?.copyWith(color: MsPalette.primary),
            ),
          ],
          const SizedBox(height: 8),
          MsButton(
            label: 'Đặt lịch với ${doc.fullName}',
            variant: MsButtonVariant.secondary,
            onPressed: () =>
                _send('Đặt giúp tôi ca khám với bác sĩ ${doc.fullName}'),
          ),
        ],
      ),
    );
  }

  Widget _buildBookingDraftCard(
    BuildContext context,
    String turnId,
    AiBookingDraftModel draft,
    bool isConfirming,
  ) {
    final textTheme = Theme.of(context).textTheme;
    return MsFlatCard(
      backgroundColor: MsPalette.primarySoft,
      borderColor: MsPalette.primary,
      padding: const EdgeInsets.all(12),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          const MsStatusBadge(
            label: 'Phiếu đặt lịch đề xuất',
            tone: MsStatusTone.info,
            icon: Icons.event_available_outlined,
          ),
          const SizedBox(height: 8),
          Text(
            '${ClinicDateUtils.formatFullDate(draft.date)} · Buổi ${draft.shiftName} (${draft.shiftHoursLabel})',
            style: textTheme.titleSmall,
          ),
          const SizedBox(height: 4),
          Text(
            '${draft.specialtyName ?? "Khám đa khoa"} · ${draft.doctorName ?? "Phòng khám sắp xếp bác sĩ"}',
            style: textTheme.bodyMedium,
          ),
          if (draft.designationFee != null && draft.designationFee! > 0) ...[
            const SizedBox(height: 4),
            Text(
              'Phụ phí chỉ định: ${ClinicDateUtils.formatVnd(draft.designationFee!)}',
              style: textTheme.bodySmall?.copyWith(color: MsPalette.primary),
            ),
          ],
          if (draft.note != null && draft.note!.isNotEmpty) ...[
            const SizedBox(height: 6),
            Text(draft.note!, style: textTheme.bodySmall),
          ],
          const SizedBox(height: 12),
          MsButton(
            label: 'Xác nhận đặt lịch ngay',
            icon: Icons.check_circle_outline,
            fullWidth: true,
            isLoading: isConfirming,
            onPressed: () async {
              final pass =
                  await ref.read(aiChatProvider.notifier).confirmBookingDraft(
                        turnId: turnId,
                        draft: draft,
                      );
              if (pass != null && context.mounted) {
                await showQrPassSheet(context, pass);
              }
            },
          ),
        ],
      ),
    );
  }

  Widget _buildStreamingBubble(BuildContext context, String draftText) {
    final textTheme = Theme.of(context).textTheme;
    return Row(
      crossAxisAlignment: CrossAxisAlignment.start,
      children: [
        const CircleAvatar(
          radius: 17,
          backgroundColor: MsPalette.primary,
          child: SizedBox(
            width: 16,
            height: 16,
            child: CircularProgressIndicator(
              strokeWidth: 2,
              color: MsPalette.onPrimary,
            ),
          ),
        ),
        const SizedBox(width: 9),
        Expanded(
          child: MsFlatCard(
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                Text(
                  draftText.isEmpty
                      ? 'Trợ lý AI đang đọc thông tin và chuẩn bị câu trả lời...'
                      : draftText,
                  style: textTheme.bodyMedium?.copyWith(
                    color: MsPalette.ink,
                    height: 1.5,
                  ),
                ),
                const SizedBox(height: 8),
                Align(
                  alignment: Alignment.centerRight,
                  child: TextButton.icon(
                    onPressed: () =>
                        ref.read(aiChatProvider.notifier).stopStreaming(),
                    icon: const Icon(Icons.stop_circle_outlined, size: 18),
                    label: const Text('Dừng trả lời'),
                  ),
                ),
              ],
            ),
          ),
        ),
      ],
    );
  }

  Widget _buildErrorRecoveryCard(BuildContext context, String message) {
    final textTheme = Theme.of(context).textTheme;
    final lastUserText = ref
        .read(aiChatProvider)
        .turns
        .where((t) => t.isUser)
        .map((t) => t.content)
        .lastOrNull;

    return MsFlatCard(
      borderColor: MsPalette.error,
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Row(
            children: [
              const Icon(Icons.info_outline, color: MsPalette.error, size: 20),
              const SizedBox(width: 8),
              Expanded(
                child: Text(
                  message,
                  style: textTheme.bodyMedium?.copyWith(color: MsPalette.error),
                ),
              ),
            ],
          ),
          const SizedBox(height: 12),
          Wrap(
            spacing: 8,
            runSpacing: 8,
            children: [
              MsButton(
                label: 'Thử gửi lại',
                variant: MsButtonVariant.secondary,
                icon: Icons.refresh_rounded,
                onPressed: () => ref.read(aiChatProvider.notifier).retryLast(),
              ),
              MsButton(
                label: 'Chat với Nhân viên CSKH',
                icon: Icons.support_agent_rounded,
                onPressed: () => _handoffToHumanSupport(lastUserText),
              ),
            ],
          ),
        ],
      ),
    );
  }

  Widget _buildPendingPhotoPreview(
    BuildContext context,
    PickedPhotoData photo,
  ) {
    return Container(
      padding: const EdgeInsets.fromLTRB(16, 8, 16, 4),
      color: MsPalette.surface,
      child: Row(
        children: [
          ClipRRect(
            borderRadius: BorderRadius.circular(8),
            child: Image.memory(
              photo.previewBytes,
              width: 54,
              height: 54,
              fit: BoxFit.cover,
            ),
          ),
          const SizedBox(width: 10),
          const Expanded(
            child: Text('Ảnh vùng da đã sẵn sàng gửi kèm câu hỏi'),
          ),
          IconButton(
            tooltip: 'Gỡ ảnh đính kèm',
            onPressed: () =>
                ref.read(aiChatProvider.notifier).setPendingPhoto(null),
            icon: const Icon(Icons.close_rounded),
          ),
        ],
      ),
    );
  }

  Widget _buildComposer(BuildContext context, AiChatState chatState) {
    return Container(
      padding: const EdgeInsets.fromLTRB(14, 8, 14, 12),
      decoration: const BoxDecoration(
        color: MsPalette.surface,
        border: Border(top: BorderSide(color: MsPalette.border)),
      ),
      child: Row(
        children: [
          IconButton(
            tooltip: 'Đính kèm ảnh vùng da',
            constraints: const BoxConstraints(
              minWidth: MsTheme.minTouchSize,
              minHeight: MsTheme.minTouchSize,
            ),
            onPressed: chatState.isStreaming ? null : _pickPhoto,
            icon: const Icon(
              Icons.add_photo_alternate_outlined,
              color: MsPalette.primary,
            ),
          ),
          const SizedBox(width: 4),
          Expanded(
            child: TextField(
              controller: _messageController,
              maxLength: 1000,
              minLines: 1,
              maxLines: 3,
              enabled: !chatState.isStreaming,
              textInputAction: TextInputAction.send,
              onSubmitted: (_) => _send(),
              decoration: const InputDecoration(
                counterText: '',
                hintText: 'Hỏi Trợ lý AI của bạn...',
              ),
            ),
          ),
          const SizedBox(width: 8),
          IconButton.filled(
            tooltip: 'Gửi câu hỏi AI',
            onPressed: chatState.isStreaming ? null : _send,
            icon: const Icon(Icons.send_rounded),
            style: IconButton.styleFrom(
              backgroundColor: MsPalette.primary,
              foregroundColor: MsPalette.onPrimary,
              minimumSize:
                  const Size(MsTheme.minTouchSize, MsTheme.minTouchSize),
              shape: const CircleBorder(),
            ),
          ),
        ],
      ),
    );
  }
}

