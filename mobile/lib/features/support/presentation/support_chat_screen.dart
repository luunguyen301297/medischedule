import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';

import '../../../core/theme/ms_palette.dart';
import '../../../core/theme/ms_theme.dart';
import '../../../core/utils/clinic_date_utils.dart';
import '../../../shared/widgets/ms_widgets.dart';
import '../../assistant/state/ai_care_providers.dart';
import '../models/support_models.dart';
import '../state/support_providers.dart';

/// Màn hình Chat trực tuyến thời gian thực với Nhân viên Chăm sóc Khách hàng (`AC-10`, `AC-11`, `AC-14`).
class SupportChatScreen extends ConsumerStatefulWidget {
  const SupportChatScreen({
    super.key,
    this.initialDraft = '',
  });

  final String initialDraft;

  @override
  ConsumerState<SupportChatScreen> createState() => _SupportChatScreenState();
}

class _SupportChatScreenState extends ConsumerState<SupportChatScreen> {
  static const List<String> _supportQuickTopics = <String>[
    'Hỏi thủ tục & mức hưởng thẻ BHYT',
    'Nhờ hỗ trợ dời/đổi lịch khám',
    'Thắc mắc về đơn thuốc & cách dùng',
    'Hỏi chi phí khám & hóa đơn',
  ];

  late final TextEditingController _inputController;
  final ScrollController _scrollController = ScrollController();
  late final SupportChatNotifier _supportNotifier;
  int _lastRenderedCount = 0;

  @override
  void initState() {
    super.initState();
    _inputController = TextEditingController(text: widget.initialDraft);
    _supportNotifier = ref.read(supportChatProvider.notifier);
    WidgetsBinding.instance.addPostFrameCallback((_) {
      _supportNotifier.openAndConnect();
    });
  }

  @override
  void dispose() {
    _supportNotifier.disconnectStream();
    _inputController.dispose();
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

  Future<void> _handleSend([String? preset]) async {
    final text = (preset ?? _inputController.text).trim();
    if (text.isEmpty) return;
    if (preset == null) {
      _inputController.clear();
    }
    final ok = await ref.read(supportChatProvider.notifier).send(text);
    if (ok && mounted) {
      _scrollToBottom();
    }
  }

  String _formatTime(String rawIso) {
    final hhmm = ClinicDateUtils.extractHhMm(rawIso);
    if (hhmm != null) return hhmm;
    return '';
  }

  @override
  Widget build(BuildContext context) {
    final state = ref.watch(supportChatProvider);
    final contact = ref.watch(clinicContactProvider).asData?.value;
    final textTheme = Theme.of(context).textTheme;

    if (state.messages.length != _lastRenderedCount) {
      _lastRenderedCount = state.messages.length;
      _scrollToBottom();
    }

    final statusSubtitle = state.conversation?.statusLabelVi ??
        (state.isConnectedRealtime
            ? 'Đang kết nối trực tuyến với quầy CSKH'
            : 'Đội ngũ CSKH sẽ phản hồi ngay khi tiếp nhận');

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
            Container(
              width: 38,
              height: 38,
              decoration: const BoxDecoration(
                color: MsPalette.primaryTint,
                shape: BoxShape.circle,
              ),
              child: const Icon(
                Icons.support_agent_rounded,
                color: MsPalette.primary,
                size: 21,
              ),
            ),
            const SizedBox(width: 10),
            Expanded(
              child: Column(
                crossAxisAlignment: CrossAxisAlignment.start,
                children: [
                  Text(
                    'Chăm sóc khách hàng',
                    maxLines: 1,
                    overflow: TextOverflow.ellipsis,
                    style: textTheme.titleSmall?.copyWith(
                      color: MsPalette.primary,
                      fontWeight: FontWeight.w700,
                    ),
                  ),
                  Text(
                    statusSubtitle,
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
          IconButton(
            tooltip: 'Tải lại hội thoại',
            constraints: const BoxConstraints(
              minWidth: MsTheme.minTouchSize,
              minHeight: MsTheme.minTouchSize,
            ),
            onPressed: () =>
                ref.read(supportChatProvider.notifier).openAndConnect(),
            icon: const Icon(Icons.refresh_rounded),
          ),
        ],
      ),
      body: SafeArea(
        top: false,
        child: Column(
          children: [
            if (contact != null)
              Container(
                width: double.infinity,
                padding:
                    const EdgeInsets.symmetric(horizontal: 16, vertical: 8),
                decoration: const BoxDecoration(
                  color: MsPalette.primarySoft,
                  border: Border(bottom: BorderSide(color: MsPalette.border)),
                ),
                child: Text(
                  'Tổng đài: ${contact.hotline} · ${contact.workingHours}',
                  maxLines: 2,
                  overflow: TextOverflow.ellipsis,
                  style: textTheme.bodySmall?.copyWith(
                    color: MsPalette.ink,
                    fontWeight: FontWeight.w500,
                  ),
                ),
              ),
            if (state.errorMessage != null &&
                state.errorMessage!.isNotEmpty)
              Padding(
                padding: const EdgeInsets.fromLTRB(16, 10, 16, 0),
                child: MsFlatCard(
                  borderColor: MsPalette.error,
                  padding: const EdgeInsets.all(10),
                  child: Row(
                    children: [
                      const Icon(
                        Icons.error_outline,
                        color: MsPalette.error,
                        size: 18,
                      ),
                      const SizedBox(width: 8),
                      Expanded(
                        child: Text(
                          state.errorMessage!,
                          style: textTheme.bodySmall?.copyWith(
                            color: MsPalette.error,
                          ),
                        ),
                      ),
                    ],
                  ),
                ),
              ),
            Expanded(
              child: state.isLoading
                  ? ListView.separated(
                      padding: const EdgeInsets.all(16),
                      itemCount: 3,
                      separatorBuilder: (_, _) => const SizedBox(height: 12),
                      itemBuilder: (_, _) => const MsSkeleton(height: 68),
                    )
                  : state.messages.isEmpty
                      ? _buildWelcomeEmptyState(context)
                      : ListView.separated(
                          controller: _scrollController,
                          padding: const EdgeInsets.fromLTRB(16, 16, 16, 16),
                          itemCount: state.messages.length,
                          separatorBuilder: (_, _) =>
                              const SizedBox(height: 12),
                          itemBuilder: (context, index) =>
                              _buildMessageBubble(
                            context,
                            state.messages[index],
                          ),
                        ),
            ),
            _buildQuickChips(context),
            _buildComposer(context, state.isSending),
          ],
        ),
      ),
    );
  }

  Widget _buildWelcomeEmptyState(BuildContext context) {
    final textTheme = Theme.of(context).textTheme;
    return SingleChildScrollView(
      padding: const EdgeInsets.all(20),
      child: MsFlatCard(
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            const MsStatusBadge(
              label: 'Hỗ trợ trực tiếp bởi Nhân viên phòng khám',
              tone: MsStatusTone.success,
              icon: Icons.verified_user_outlined,
            ),
            const SizedBox(height: 12),
            Text(
              'Đội ngũ Chăm sóc Khách hàng xin nghe!',
              style: textTheme.titleMedium,
            ),
            const SizedBox(height: 6),
            Text(
              'Bạn có thể để lại câu hỏi về bảo hiểm y tế, viện phí, hỗ trợ dời lịch đặc biệt hoặc phản ánh sau khi khám và dùng thuốc. '
              'Nhân viên trực sẽ phản hồi trực tiếp ngay tại đây.',
              style: textTheme.bodyMedium,
            ),
          ],
        ),
      ),
    );
  }

  Widget _buildMessageBubble(BuildContext context, SupportMessageModel msg) {
    final textTheme = Theme.of(context).textTheme;
    final timeText = _formatTime(msg.createdAt);

    if (msg.isFromCustomer) {
      return Align(
        alignment: Alignment.centerRight,
        child: ConstrainedBox(
          constraints: const BoxConstraints(maxWidth: 310),
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.end,
            children: [
              Container(
                padding:
                    const EdgeInsets.symmetric(horizontal: 14, vertical: 11),
                decoration: const BoxDecoration(
                  color: MsPalette.primary,
                  borderRadius: BorderRadius.only(
                    topLeft: Radius.circular(16),
                    topRight: Radius.circular(16),
                    bottomLeft: Radius.circular(16),
                    bottomRight: Radius.circular(4),
                  ),
                ),
                child: Text(
                  msg.body,
                  style: textTheme.bodyMedium?.copyWith(
                    color: MsPalette.onPrimary,
                    height: 1.45,
                  ),
                ),
              ),
              if (timeText.isNotEmpty) ...[
                const SizedBox(height: 3),
                Text(timeText, style: textTheme.labelSmall),
              ],
            ],
          ),
        ),
      );
    }

    return Row(
      crossAxisAlignment: CrossAxisAlignment.start,
      children: [
        const CircleAvatar(
          radius: 16,
          backgroundColor: MsPalette.primary,
          child: Icon(
            Icons.support_agent_rounded,
            color: MsPalette.onPrimary,
            size: 17,
          ),
        ),
        const SizedBox(width: 8),
        Expanded(
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              Container(
                padding: const EdgeInsets.all(13),
                decoration: BoxDecoration(
                  color: MsPalette.surface,
                  borderRadius: const BorderRadius.only(
                    topLeft: Radius.circular(4),
                    topRight: Radius.circular(16),
                    bottomLeft: Radius.circular(16),
                    bottomRight: Radius.circular(16),
                  ),
                  border: Border.all(color: MsPalette.border),
                ),
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    Text(
                      'Nhân viên CSKH',
                      style: textTheme.labelMedium?.copyWith(
                        color: MsPalette.primary,
                        fontWeight: FontWeight.w700,
                      ),
                    ),
                    const SizedBox(height: 4),
                    Text(
                      msg.body,
                      style: textTheme.bodyMedium?.copyWith(
                        color: MsPalette.ink,
                        height: 1.45,
                      ),
                    ),
                  ],
                ),
              ),
              if (timeText.isNotEmpty) ...[
                const SizedBox(height: 3),
                Padding(
                  padding: const EdgeInsets.only(left: 4),
                  child: Text(timeText, style: textTheme.labelSmall),
                ),
              ],
            ],
          ),
        ),
      ],
    );
  }

  Widget _buildQuickChips(BuildContext context) {
    return Container(
      color: MsPalette.surface,
      padding: const EdgeInsets.fromLTRB(12, 8, 12, 4),
      child: SingleChildScrollView(
        scrollDirection: Axis.horizontal,
        child: Row(
          children: _supportQuickTopics.map((topic) {
            return Padding(
              padding: const EdgeInsets.only(right: 8),
              child: ActionChip(
                label: Text(topic),
                backgroundColor: MsPalette.primaryTint,
                side: const BorderSide(color: MsPalette.border),
                onPressed: () {
                  _inputController
                    ..text = topic
                    ..selection =
                        TextSelection.collapsed(offset: topic.length);
                },
              ),
            );
          }).toList(growable: false),
        ),
      ),
    );
  }

  Widget _buildComposer(BuildContext context, bool isSending) {
    return Container(
      padding: const EdgeInsets.fromLTRB(16, 6, 16, 12),
      decoration: const BoxDecoration(
        color: MsPalette.surface,
        border: Border(top: BorderSide(color: MsPalette.border)),
      ),
      child: Row(
        children: [
          Expanded(
            child: TextField(
              controller: _inputController,
              maxLength: 2000,
              minLines: 1,
              maxLines: 3,
              textInputAction: TextInputAction.send,
              onSubmitted: (_) => _handleSend(),
              decoration: const InputDecoration(
                counterText: '',
                hintText: 'Nhập tin nhắn gửi Nhân viên CSKH...',
              ),
            ),
          ),
          const SizedBox(width: 8),
          IconButton.filled(
            tooltip: 'Gửi tin nhắn CSKH',
            onPressed: isSending ? null : _handleSend,
            icon: isSending
                ? const SizedBox(
                    width: 18,
                    height: 18,
                    child: CircularProgressIndicator(
                      strokeWidth: 2,
                      color: MsPalette.onPrimary,
                    ),
                  )
                : const Icon(Icons.send_rounded),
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

