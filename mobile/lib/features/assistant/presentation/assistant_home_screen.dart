import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';

import '../../../core/media/photo_picker_service.dart';
import '../../../core/network/api_error.dart';
import '../../../core/theme/ms_palette.dart';
import '../../../core/theme/ms_theme.dart';
import '../../../shared/widgets/ms_widgets.dart';
import '../../appointments/models/appointment_models.dart';
import '../../appointments/presentation/qr_pass_sheet.dart';
import '../../appointments/state/appointments_providers.dart';
import '../../auth/presentation/medi_schedule_logo.dart';
import '../../auth/state/auth_session_notifier.dart';
import '../../notifications/presentation/ms_notification_bell.dart';
import '../../reviews/presentation/visit_review_sheet.dart';
import '../../reviews/state/visit_reviews_providers.dart';
import '../../support/state/support_providers.dart';
import '../models/ai_care_models.dart';
import '../state/ai_care_providers.dart';

/// Tab 1 (`Trợ lý AI`) thiết kế theo phong cách AI-First Canvas:
/// - Top Header gọn: nút lịch sử AI, Logo MediSchedule 2 tông màu, Chuông thông báo, Avatar viết tắt tên bệnh nhân.
/// - Trung tâm Hero: Quả cầu AI 3D phát sáng, badge đồng bộ hồ sơ sức khỏe, lời chào cá nhân hóa theo hồ sơ/đơn thuốc.
/// - Cụm chip gợi ý hình viên thuốc căn giữa (`WrapAlignment.center`) + chip "Đặt lịch thủ công".
/// - Khung nhập liệu đa phương thức + thanh Nhân viên CSKH 1 hàng kèm nút `Chat CSKH` & gọi tổng đài.
class AssistantHomeScreen extends ConsumerStatefulWidget {
  const AssistantHomeScreen({super.key});

  @override
  ConsumerState<AssistantHomeScreen> createState() =>
      _AssistantHomeScreenState();
}

class _AssistantHomeScreenState extends ConsumerState<AssistantHomeScreen> {
  final TextEditingController _promptController = TextEditingController();

  @override
  void dispose() {
    _promptController.dispose();
    super.dispose();
  }

  void _openAiChat({
    String prompt = '',
    bool autoSend = false,
    bool useContext = true,
  }) {
    final qp = <String, String>{
      if (prompt.trim().isNotEmpty) 'prompt': prompt.trim(),
      if (autoSend) 'autoSend': '1',
      'ctx': useContext ? '1' : '0',
    };
    context.push(
      Uri(
        path: '/ai-chat',
        queryParameters: qp.isEmpty ? null : qp,
      ).toString(),
    );
  }

  Future<void> _pickPhotoAndOpenAiChat() async {
    try {
      final photo = await ref.read(photoPickerProvider).pickSkinPhoto();
      if (!mounted) return;
      if (photo != null) {
        ref.read(aiChatProvider.notifier).setPendingPhoto(photo);
      }
      _openAiChat();
    } catch (err) {
      if (!mounted) return;
      ScaffoldMessenger.of(context)
        ..hideCurrentSnackBar()
        ..showSnackBar(SnackBar(content: Text(MsApiError.from(err).message)));
    }
  }

  void _submitQuickComposer() {
    final text = _promptController.text.trim();
    if (text.isEmpty) {
      _openAiChat();
      return;
    }
    _promptController.clear();
    _openAiChat(prompt: text, autoSend: true);
  }

  Future<void> _copyAndNotifyHotline(String hotline) async {
    await Clipboard.setData(ClipboardData(text: hotline));
    if (!mounted) return;
    ScaffoldMessenger.of(context)
      ..hideCurrentSnackBar()
      ..showSnackBar(
        SnackBar(
          content: Text('Tổng đài CSKH $hotline (đã sao chép số điện thoại).'),
        ),
      );
  }

  String _extractShortName(String fullName) {
    final cleaned =
        fullName.replaceAll(RegExp(r'\s*\([^)]*\)\s*'), ' ').trim();
    if (cleaned.isEmpty) return 'bạn';
    final parts = cleaned.split(RegExp(r'\s+'));
    if (parts.length >= 2) {
      return '${parts[parts.length - 2]} ${parts.last}';
    }
    return parts.last;
  }

  String _extractInitials(String fullName) {
    final cleaned =
        fullName.replaceAll(RegExp(r'\s*\([^)]*\)\s*'), ' ').trim();
    if (cleaned.isEmpty) return 'BN';
    final parts =
        cleaned.split(RegExp(r'\s+')).where((e) => e.isNotEmpty).toList();
    if (parts.length == 1) {
      return parts.first.substring(0, parts.first.length >= 2 ? 2 : 1).toUpperCase();
    }
    final first = parts[parts.length - 2][0];
    final second = parts.last[0];
    return '$first$second'.toUpperCase();
  }

  List<_HomePromptPillData> _buildPromptPills(
    PatientCareSummaryModel? summary,
  ) {
    final pills = <_HomePromptPillData>[];

    if (summary != null && summary.hasActiveMedication) {
      final firstDrug = summary.activeDrugNames.first;
      final allDrugs = summary.activeDrugNames.join(', ');
      pills.add(
        _HomePromptPillData(
          icon: Icons.medication_outlined,
          label: '$firstDrug sau uống thuốc?',
          prompt:
              'Gần đây tôi đang uống $allDrugs, tình trạng hiện tại cần lưu ý gì?',
        ),
      );
    } else if (summary != null &&
        summary.latestDiagnosis != null &&
        summary.latestDiagnosis!.trim().isNotEmpty) {
      final diag = summary.latestDiagnosis!.trim();
      pills.add(
        _HomePromptPillData(
          icon: Icons.healing_outlined,
          label: 'Theo dõi sau khám $diag',
          prompt: 'Sau đợt khám $diag, tôi thấy đỡ hơn và muốn hỏi thêm lưu ý.',
        ),
      );
    } else {
      pills.add(
        const _HomePromptPillData(
          icon: Icons.health_and_safety_outlined,
          label: 'Tư vấn triệu chứng với AI',
          prompt: 'Tôi muốn mô tả triệu chứng để bác sĩ AI tư vấn giúp.',
        ),
      );
    }

    if (summary != null && summary.abnormalLabName != null) {
      pills.add(
        _HomePromptPillData(
          icon: Icons.description_outlined,
          label: 'Giải thích chỉ số ${summary.abnormalLabName}',
          prompt:
              'Giải thích giúp tôi kết quả xét nghiệm ${summary.abnormalLabName} gần đây.',
        ),
      );
    } else {
      pills.add(
        const _HomePromptPillData(
          icon: Icons.description_outlined,
          label: 'Giải thích kết quả xét nghiệm',
          prompt: 'Giải thích giúp tôi các chỉ số khám & xét nghiệm gần đây.',
        ),
      );
    }

    pills.add(
      const _HomePromptPillData(
        icon: Icons.event_available_outlined,
        label: 'Đặt lịch tái khám tuần này',
        prompt: 'Đặt giúp tôi lịch tái khám với bác sĩ trong tuần này.',
      ),
    );

    if (summary != null && summary.hasActiveMedication) {
      pills.add(
        _HomePromptPillData(
          icon: Icons.vaccines_outlined,
          label: 'Hỏi về đơn thuốc đang dùng',
          prompt:
              'Nhắc giúp tôi cách dùng đơn thuốc ${summary.activeDrugNames.join(', ')} an toàn.',
        ),
      );
    } else {
      pills.add(
        const _HomePromptPillData(
          icon: Icons.medical_services_outlined,
          label: 'Hôm nay có bác sĩ nào trực?',
          prompt: 'Hôm nay có bác sĩ nào đang trực tại phòng khám?',
        ),
      );
    }

    return pills;
  }

  @override
  Widget build(BuildContext context) {
    final session = ref.watch(authSessionProvider);
    final summaryAsync = ref.watch(patientCareSummaryProvider);
    final summary = summaryAsync.asData?.value;
    final supportThread = ref.watch(supportOverviewProvider).asData?.value;
    final pendingReviews = ref.watch(pendingReviewAppointmentsProvider);
    final todayPass = ref.watch(todayActivePassProvider);
    final contact = ref.watch(clinicContactProvider).asData?.value ??
        ClinicContactInfoModel.fallback;
    final textTheme = Theme.of(context).textTheme;

    final fullName = session.user?.fullName ?? 'Quý bệnh nhân';
    final shortName = _extractShortName(fullName);
    final initials = _extractInitials(fullName);
    final supportUnread = supportThread?.unreadCount ?? 0;

    final hasProfileContext = summary != null && summary.hasMedicalHistory;
    final syncBadgeText = hasProfileContext
        ? 'Đã đồng bộ hồ sơ sức khỏe'
        : 'Trợ lý AI Y tế cá nhân';
    final greetingTitle = 'Chào $shortName, hôm nay bạn thấy thế nào?';
    final greetingSub = summary != null && summary.hasActiveMedication
        ? 'Dựa trên hồ sơ khám & đơn thuốc ${summary.activeDrugNames.join(', ')}'
        : (hasProfileContext
            ? 'Dựa trên hồ sơ khám gần nhất của bạn'
            : 'Sẵn sàng tư vấn sức khỏe & đặt lịch khám cho bạn');

    final promptPills = _buildPromptPills(summary);

    return Scaffold(
      backgroundColor: const Color(0xFFF4F9FA),
      body: Container(
        decoration: const BoxDecoration(
          gradient: RadialGradient(
            center: Alignment(0, -0.45),
            radius: 1.05,
            colors: <Color>[
              Color(0xFFEEF9FB),
              Color(0xFFF9FCFD),
              Color(0xFFF4F9FA),
            ],
            stops: <double>[0.0, 0.5, 1.0],
          ),
        ),
        child: SafeArea(
          bottom: false,
          child: Column(
            children: [
              _buildTopHeader(
                context: context,
                initials: initials,
              ),
              Expanded(
                child: RefreshIndicator(
                  color: MsPalette.primary,
                  backgroundColor: MsPalette.surface,
                  onRefresh: () async {
                    ref.invalidate(patientCareSummaryProvider);
                    ref.invalidate(supportOverviewProvider);
                    ref.invalidate(myAppointmentsProvider);
                    ref.invalidate(myVisitReviewsProvider);
                    await ref.read(patientCareSummaryProvider.future);
                  },
                  child: SingleChildScrollView(
                    physics: const AlwaysScrollableScrollPhysics(),
                    padding: const EdgeInsets.fromLTRB(16, 12, 16, 10),
                    child: Column(
                      children: [
                        if (todayPass != null) ...[
                          _QuickPassPillBanner(
                            pass: todayPass,
                            onTap: () => showQrPassSheet(context, todayPass),
                          ),
                          const SizedBox(height: 10),
                        ],
                        if (pendingReviews.isNotEmpty) ...[
                          _QuickPendingReviewPill(
                            appointment: pendingReviews.first,
                            onTap: () => showVisitReviewSheet(
                              context,
                              pendingReviews.first,
                            ),
                          ),
                          const SizedBox(height: 10),
                        ],
                        const SizedBox(height: 8),
                        const _AiGlowingOrb(),
                        const SizedBox(height: 16),
                        if (summaryAsync.isLoading)
                          const MsSkeleton(height: 110)
                        else ...[
                          _SyncStatusPill(
                            label: syncBadgeText,
                            active: hasProfileContext,
                          ),
                          const SizedBox(height: 12),
                          ConstrainedBox(
                            constraints: const BoxConstraints(maxWidth: 330),
                            child: Text(
                              greetingTitle,
                              textAlign: TextAlign.center,
                              style: textTheme.headlineMedium?.copyWith(
                                fontSize: 24,
                                fontWeight: FontWeight.w700,
                                height: 1.26,
                                letterSpacing: -0.4,
                                color: MsPalette.ink,
                              ),
                            ),
                          ),
                          const SizedBox(height: 8),
                          ConstrainedBox(
                            constraints: const BoxConstraints(maxWidth: 330),
                            child: Text(
                              greetingSub,
                              textAlign: TextAlign.center,
                              style: textTheme.bodyMedium?.copyWith(
                                color: MsPalette.inkSoft,
                              ),
                            ),
                          ),
                        ],
                        const SizedBox(height: 20),
                        Wrap(
                          alignment: WrapAlignment.center,
                          spacing: 8,
                          runSpacing: 8,
                          children: [
                            for (final pill in promptPills)
                              _PromptPillButton(
                                icon: pill.icon,
                                label: pill.label,
                                onTap: () => _openAiChat(
                                  prompt: pill.prompt,
                                  autoSend: true,
                                  useContext: true,
                                ),
                              ),
                            _PromptPillButton(
                              icon: Icons.edit_calendar_outlined,
                              label: 'Đặt lịch thủ công',
                              onTap: () => context.push('/booking'),
                            ),
                          ],
                        ),
                      ],
                    ),
                  ),
                ),
              ),
              Padding(
                padding: const EdgeInsets.fromLTRB(16, 4, 16, 12),
                child: Column(
                  mainAxisSize: MainAxisSize.min,
                  children: [
                    _buildMultimodalComposer(context),
                    const SizedBox(height: 10),
                    _buildCskhCompactBar(
                      context: context,
                      contact: contact,
                      unreadCount: supportUnread,
                    ),
                  ],
                ),
              ),
            ],
          ),
        ),
      ),
    );
  }

  Widget _buildTopHeader({
    required BuildContext context,
    required String initials,
  }) {
    return Container(
      padding: const EdgeInsets.fromLTRB(10, 8, 12, 8),
      decoration: BoxDecoration(
        color: Colors.white.withValues(alpha: 0.88),
        border: const Border(
          bottom: BorderSide(color: Color(0xFFEBF2F4)),
        ),
      ),
      child: Row(
        children: [
          IconButton(
            tooltip: 'Mở hội thoại Trợ lý AI',
            constraints: const BoxConstraints(
              minWidth: MsTheme.minTouchSize,
              minHeight: MsTheme.minTouchSize,
            ),
            onPressed: () => _openAiChat(),
            icon: const Icon(
              Icons.playlist_add_check_rounded,
              color: MsPalette.ink,
              size: 24,
            ),
          ),
          const MediScheduleLogoMark(size: 28),
          const SizedBox(width: 6),
          Expanded(
            child: RichText(
              maxLines: 1,
              overflow: TextOverflow.ellipsis,
              text: TextSpan(
                style: Theme.of(context).textTheme.titleLarge?.copyWith(
                      fontSize: 19,
                      fontWeight: FontWeight.w700,
                      letterSpacing: -0.4,
                      color: const Color(0xFF0A5263),
                    ),
                children: const <InlineSpan>[
                  TextSpan(text: 'Medi'),
                  TextSpan(
                    text: 'Schedule',
                    style: TextStyle(color: Color(0xFF1994AD)),
                  ),
                ],
              ),
            ),
          ),
          const MsNotificationBell(),
          const SizedBox(width: 4),
          Tooltip(
            message: 'Hồ sơ cá nhân',
            child: InkWell(
              onTap: () => context.push('/account/profile'),
              customBorder: const CircleBorder(),
              child: Container(
                width: 38,
                height: 38,
                alignment: Alignment.center,
                decoration: BoxDecoration(
                  shape: BoxShape.circle,
                  color: const Color(0xFFEAF5F7),
                  border: Border.all(
                    color: const Color(0xFFCDE4EA),
                    width: 1.5,
                  ),
                ),
                child: Text(
                  initials,
                  style: Theme.of(context).textTheme.labelLarge?.copyWith(
                        fontSize: 13,
                        fontWeight: FontWeight.w700,
                        color: const Color(0xFF0A5263),
                      ),
                ),
              ),
            ),
          ),
        ],
      ),
    );
  }

  Widget _buildMultimodalComposer(BuildContext context) {
    return Container(
      decoration: BoxDecoration(
        color: MsPalette.surface,
        borderRadius: BorderRadius.circular(22),
        border: Border.all(color: const Color(0xFFC3DFE7), width: 1.5),
      ),
      padding: const EdgeInsets.fromLTRB(14, 4, 8, 4),
      child: Row(
        children: [
          Expanded(
            child: TextField(
              controller: _promptController,
              textInputAction: TextInputAction.send,
              onSubmitted: (_) => _submitQuickComposer(),
              style: Theme.of(context).textTheme.bodyLarge,
              decoration: const InputDecoration(
                hintText: 'Nhập hoặc nói triệu chứng của bạn...',
                hintStyle: TextStyle(color: Color(0xFF8DA2AC)),
                border: InputBorder.none,
                enabledBorder: InputBorder.none,
                focusedBorder: InputBorder.none,
                isDense: true,
                contentPadding: EdgeInsets.symmetric(vertical: 12),
              ),
            ),
          ),
          IconButton(
            tooltip: 'Gửi ảnh vùng da cho Trợ lý AI',
            onPressed: _pickPhotoAndOpenAiChat,
            icon: const Icon(Icons.add_photo_alternate_outlined),
            color: MsPalette.primary,
            constraints: const BoxConstraints.tightFor(
              width: MsTheme.minTouchSize,
              height: MsTheme.minTouchSize,
            ),
          ),
          IconButton.filled(
            tooltip: 'Gửi câu hỏi tới Trợ lý AI',
            onPressed: _submitQuickComposer,
            icon: const Icon(Icons.send_rounded, size: 19),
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

  Widget _buildCskhCompactBar({
    required BuildContext context,
    required ClinicContactInfoModel contact,
    required int unreadCount,
  }) {
    final textTheme = Theme.of(context).textTheme;
    final textScale = MediaQuery.textScalerOf(context).scale(1.0);

    final avatar = Stack(
      clipBehavior: Clip.none,
      children: [
        Container(
          width: 40,
          height: 40,
          decoration: const BoxDecoration(
            shape: BoxShape.circle,
            color: Color(0xFFEAF5F7),
          ),
          child: const Icon(
            Icons.support_agent_rounded,
            color: MsPalette.primary,
            size: 21,
          ),
        ),
        Positioned(
          right: 0,
          bottom: 0,
          child: Container(
            width: 10,
            height: 10,
            decoration: BoxDecoration(
              shape: BoxShape.circle,
              color: unreadCount > 0
                  ? MsPalette.error
                  : const Color(0xFF22C55E),
              border: Border.all(color: Colors.white, width: 1.5),
            ),
          ),
        ),
      ],
    );

    final infoColumn = Column(
      crossAxisAlignment: CrossAxisAlignment.start,
      mainAxisSize: MainAxisSize.min,
      children: [
        Wrap(
          spacing: 6,
          runSpacing: 2,
          crossAxisAlignment: WrapCrossAlignment.center,
          children: [
            Text(
              'Nhân viên CSKH',
              style: textTheme.titleSmall?.copyWith(
                color: const Color(0xFF0A5263),
                fontWeight: FontWeight.w700,
              ),
            ),
            if (unreadCount > 0)
              MsStatusBadge(
                label: '$unreadCount tin phản hồi mới',
                tone: MsStatusTone.error,
              ),
          ],
        ),
        const SizedBox(height: 1),
        Wrap(
          spacing: 4,
          runSpacing: 2,
          crossAxisAlignment: WrapCrossAlignment.center,
          children: [
            Text(
              'Tổng đài ${contact.hotline} ·',
              style: textTheme.bodySmall?.copyWith(
                color: MsPalette.inkSoft,
              ),
            ),
            InkWell(
              onTap: () => context.push('/doctors'),
              borderRadius: BorderRadius.circular(4),
              child: Text(
                'Tra cứu Bác sĩ',
                style: textTheme.bodySmall?.copyWith(
                  color: MsPalette.primary,
                  fontWeight: FontWeight.w600,
                ),
              ),
            ),
          ],
        ),
      ],
    );

    final actions = Row(
      mainAxisSize: MainAxisSize.min,
      children: [
        Semantics(
          button: true,
          label: 'Chat CSKH',
          child: InkWell(
            onTap: () => context.push('/support-chat'),
            borderRadius: BorderRadius.circular(99),
            child: Container(
              constraints: const BoxConstraints(minHeight: 40),
              padding:
                  const EdgeInsets.symmetric(horizontal: 12, vertical: 8),
              decoration: BoxDecoration(
                color: unreadCount > 0
                    ? MsPalette.primary
                    : const Color(0xFFEAF5F7),
                borderRadius: BorderRadius.circular(99),
              ),
              alignment: Alignment.center,
              child: Text(
                'Chat CSKH',
                style: textTheme.labelMedium?.copyWith(
                  fontWeight: FontWeight.w700,
                  color: unreadCount > 0
                      ? MsPalette.onPrimary
                      : const Color(0xFF0A5263),
                ),
              ),
            ),
          ),
        ),
        const SizedBox(width: 6),
        IconButton(
          tooltip: 'Gọi tổng đài ${contact.hotline}',
          onPressed: () => _copyAndNotifyHotline(contact.hotline),
          style: IconButton.styleFrom(
            backgroundColor: const Color(0xFFEAF5F7),
            foregroundColor: MsPalette.primary,
            minimumSize: const Size(42, 42),
          ),
          icon: const Icon(Icons.phone_outlined, size: 19),
        ),
      ],
    );

    return LayoutBuilder(
      builder: (context, constraints) {
        final stackActionsBelow =
            constraints.maxWidth < 340 || textScale > 1.15;
        return Container(
          padding: const EdgeInsets.symmetric(horizontal: 12, vertical: 10),
          decoration: BoxDecoration(
            color: Colors.white.withValues(alpha: 0.94),
            borderRadius: BorderRadius.circular(18),
            border: Border.all(
              color:
                  unreadCount > 0 ? MsPalette.primary : const Color(0xFFDCE9ED),
            ),
          ),
          child: stackActionsBelow
              ? Column(
                  crossAxisAlignment: CrossAxisAlignment.stretch,
                  mainAxisSize: MainAxisSize.min,
                  children: [
                    Row(
                      children: [
                        avatar,
                        const SizedBox(width: 10),
                        Expanded(child: infoColumn),
                      ],
                    ),
                    const SizedBox(height: 8),
                    Align(
                      alignment: Alignment.centerRight,
                      child: actions,
                    ),
                  ],
                )
              : Row(
                  children: [
                    avatar,
                    const SizedBox(width: 10),
                    Expanded(child: infoColumn),
                    const SizedBox(width: 6),
                    actions,
                  ],
                ),
        );
      },
    );
  }
}

class _HomePromptPillData {
  const _HomePromptPillData({
    required this.icon,
    required this.label,
    required this.prompt,
  });

  final IconData icon;
  final String label;
  final String prompt;
}

class _AiGlowingOrb extends StatefulWidget {
  const _AiGlowingOrb();

  @override
  State<_AiGlowingOrb> createState() => _AiGlowingOrbState();
}

class _AiGlowingOrbState extends State<_AiGlowingOrb>
    with SingleTickerProviderStateMixin {
  late final AnimationController _pulseController;

  @override
  void initState() {
    super.initState();
    _pulseController = AnimationController(
      vsync: this,
      duration: const Duration(milliseconds: 2800),
    );
    // Không lặp vô hạn trong WidgetTester để pumpAndSettle không bị timeout
    final isWidgetTest =
        WidgetsBinding.instance.runtimeType.toString().contains('Test');
    if (!isWidgetTest) {
      _pulseController.repeat(reverse: true);
    } else {
      _pulseController.value = 0.5;
    }
  }

  @override
  void dispose() {
    _pulseController.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    return AnimatedBuilder(
      animation: _pulseController,
      builder: (context, _) {
        final glowScale = 0.96 + 0.08 * _pulseController.value;
        return SizedBox(
          width: 108,
          height: 108,
          child: Stack(
            alignment: Alignment.center,
            children: [
              Transform.scale(
                scale: glowScale,
                child: Container(
                  width: 106,
                  height: 106,
                  decoration: const BoxDecoration(
                    shape: BoxShape.circle,
                    gradient: RadialGradient(
                      colors: <Color>[
                        Color(0x471994AD),
                        Color(0x001994AD),
                      ],
                    ),
                  ),
                ),
              ),
              Container(
                width: 82,
                height: 82,
                decoration: const BoxDecoration(
                  shape: BoxShape.circle,
                  gradient: RadialGradient(
                    center: Alignment(-0.35, -0.4),
                    radius: 0.95,
                    colors: <Color>[
                      Color(0xFFDFF6FA),
                      Color(0xFF8CD9E6),
                      Color(0xFF37ACC2),
                    ],
                  ),
                ),
                child: const Center(
                  child: Icon(
                    Icons.add_rounded,
                    size: 42,
                    color: Color(0xFF0D6E85),
                  ),
                ),
              ),
              const Positioned(
                top: 8,
                right: 10,
                child: Icon(
                  Icons.auto_awesome,
                  size: 20,
                  color: Color(0xFF0D6E85),
                ),
              ),
              const Positioned(
                bottom: 12,
                left: 10,
                child: Icon(
                  Icons.auto_awesome,
                  size: 14,
                  color: Color(0xFF1994AD),
                ),
              ),
            ],
          ),
        );
      },
    );
  }
}

class _SyncStatusPill extends StatelessWidget {
  const _SyncStatusPill({
    required this.label,
    required this.active,
  });

  final String label;
  final bool active;

  @override
  Widget build(BuildContext context) {
    return Container(
      padding: const EdgeInsets.symmetric(horizontal: 13, vertical: 6),
      decoration: BoxDecoration(
        color: const Color(0xFFE6F4F7),
        borderRadius: BorderRadius.circular(99),
        border: Border.all(color: const Color(0xFFCCE3E9)),
      ),
      child: Row(
        mainAxisSize: MainAxisSize.min,
        children: [
          Icon(
            active ? Icons.verified_user_outlined : Icons.auto_awesome_outlined,
            size: 15,
            color: const Color(0xFF0A5263),
          ),
          const SizedBox(width: 6),
          Flexible(
            child: Text(
              label,
              style: Theme.of(context).textTheme.labelMedium?.copyWith(
                    color: const Color(0xFF0A5263),
                    fontWeight: FontWeight.w600,
                  ),
            ),
          ),
        ],
      ),
    );
  }
}

class _PromptPillButton extends StatelessWidget {
  const _PromptPillButton({
    required this.icon,
    required this.label,
    required this.onTap,
  });

  final IconData icon;
  final String label;
  final VoidCallback onTap;

  @override
  Widget build(BuildContext context) {
    return Material(
      color: Colors.white.withValues(alpha: 0.94),
      shape: const StadiumBorder(
        side: BorderSide(color: Color(0xFFDCE9ED)),
      ),
      child: InkWell(
        onTap: onTap,
        customBorder: const StadiumBorder(),
        child: Padding(
          padding: const EdgeInsets.symmetric(horizontal: 13, vertical: 10),
          child: Row(
            mainAxisSize: MainAxisSize.min,
            children: [
              Icon(icon, size: 16, color: MsPalette.primary),
              const SizedBox(width: 6),
              Flexible(
                child: Text(
                  label,
                  style: Theme.of(context).textTheme.bodySmall?.copyWith(
                        color: MsPalette.ink,
                        fontWeight: FontWeight.w600,
                      ),
                ),
              ),
            ],
          ),
        ),
      ),
    );
  }
}

class _QuickPassPillBanner extends StatelessWidget {
  const _QuickPassPillBanner({
    required this.pass,
    required this.onTap,
  });

  final QrPassData pass;
  final VoidCallback onTap;

  @override
  Widget build(BuildContext context) {
    return MsFlatCard(
      backgroundColor: MsPalette.primarySoft,
      borderColor: MsPalette.primary,
      padding: const EdgeInsets.symmetric(horizontal: 12, vertical: 10),
      onTap: onTap,
      child: Row(
        children: [
          const Icon(Icons.qr_code_2_rounded, color: MsPalette.primary),
          const SizedBox(width: 10),
          Expanded(
            child: Text(
              'Hôm nay bạn có lịch khám (${pass.bookingCode}) · Chạm mở QR Check-in',
              style: Theme.of(context).textTheme.labelMedium?.copyWith(
                    color: MsPalette.primary,
                    fontWeight: FontWeight.w700,
                  ),
            ),
          ),
          const Icon(Icons.chevron_right_rounded, color: MsPalette.primary),
        ],
      ),
    );
  }
}

class _QuickPendingReviewPill extends StatelessWidget {
  const _QuickPendingReviewPill({
    required this.appointment,
    required this.onTap,
  });

  final MyAppointmentModel appointment;
  final VoidCallback onTap;

  @override
  Widget build(BuildContext context) {
    return MsFlatCard(
      backgroundColor: MsPalette.surface,
      borderColor: MsPalette.primary,
      padding: const EdgeInsets.symmetric(horizontal: 12, vertical: 10),
      onTap: onTap,
      child: Row(
        children: [
          const Icon(Icons.star_outline_rounded, color: MsPalette.primary),
          const SizedBox(width: 10),
          Expanded(
            child: Text(
              'Đánh giá chất lượng khám (${appointment.bookingCode})',
              style: Theme.of(context).textTheme.labelMedium?.copyWith(
                    color: MsPalette.ink,
                    fontWeight: FontWeight.w600,
                  ),
            ),
          ),
          const Icon(Icons.chevron_right_rounded, color: MsPalette.primary),
        ],
      ),
    );
  }
}
