import 'package:flutter/gestures.dart';
import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';

import '../../../core/network/api_error.dart';
import '../../../core/theme/ms_palette.dart';
import '../../../core/theme/ms_theme.dart';
import '../../../shared/widgets/ms_widgets.dart';
import '../../appointments/presentation/qr_pass_sheet.dart';
import '../../appointments/state/appointments_providers.dart';
import '../../auth/state/auth_session_notifier.dart';
import '../../notifications/presentation/ms_notification_bell.dart';
import '../models/specialty_model.dart';
import '../state/specialties_provider.dart';

/// Tab 1 (Mặc định — AI-first): Trợ lý y tế & Khám phá chuyên khoa.
class AssistantHomeScreen extends ConsumerStatefulWidget {
  const AssistantHomeScreen({super.key});

  @override
  ConsumerState<AssistantHomeScreen> createState() =>
      _AssistantHomeScreenState();
}

class _AssistantHomeScreenState extends ConsumerState<AssistantHomeScreen> {
  static const List<String> _quickPrompts = <String>[
    'Tư vấn triệu chứng',
    'Kiểm tra ảnh da',
    'Gợi ý chuyên khoa',
  ];

  static const List<IconData> _quickPromptIcons = <IconData>[
    Icons.medical_services_outlined,
    Icons.camera_alt_outlined,
    Icons.local_hospital_outlined,
  ];

  final TextEditingController _promptController = TextEditingController();
  final PageController _specialtyPageController = PageController();
  int? _selectedSpecialtyId;

  @override
  void dispose() {
    _promptController.dispose();
    _specialtyPageController.dispose();
    super.dispose();
  }

  void _showComingSoonNotice(String actionTitle) {
    ScaffoldMessenger.of(context)
      ..hideCurrentSnackBar()
      ..showSnackBar(
        SnackBar(
          content: Text(
            '$actionTitle đã sẵn sàng khung giao diện, sẽ kết nối luồng chi tiết ở lô tiếp theo.',
          ),
        ),
      );
  }

  void _openChat([String initialPrompt = '']) {
    Navigator.of(context).push<void>(
      MaterialPageRoute<void>(
        builder: (_) => AssistantChatScreen(initialPrompt: initialPrompt),
      ),
    );
  }

  void _selectSpecialty(SpecialtyModel item) {
    setState(() {
      _selectedSpecialtyId = item.id;
    });
    _openChat('Tôi muốn tư vấn khám chuyên khoa ${item.name}');
  }

  void _openAllSpecialtiesSheet(List<SpecialtyModel> specialties) {
    if (specialties.isEmpty) {
      context.push('/doctors');
      return;
    }
    showModalBottomSheet<void>(
      context: context,
      isScrollControlled: true,
      useSafeArea: true,
      backgroundColor: MsPalette.surface,
      shape: const RoundedRectangleBorder(
        borderRadius: BorderRadius.vertical(top: Radius.circular(16)),
        side: BorderSide(color: MsPalette.border),
      ),
      builder: (_) => _AllSpecialtiesSheet(
        specialties: specialties,
        selectedSpecialtyId: _selectedSpecialtyId,
        onSelectSpecialty: (item) {
          Navigator.of(context).pop();
          _selectSpecialty(item);
        },
        onOpenDoctorsDirectory: () {
          Navigator.of(context).pop();
          context.push('/doctors');
        },
      ),
    );
  }

  @override
  Widget build(BuildContext context) {
    final session = ref.watch(authSessionProvider);
    final specialtiesAsync = ref.watch(specialtiesProvider);
    final todayPass = ref.watch(todayActivePassProvider);
    final textTheme = Theme.of(context).textTheme;

    final greetingTitle = session.isAuthenticated
        ? 'Xin chào, ${session.user!.fullName}'
        : 'Xin chào Quý khách';

    return Scaffold(
      backgroundColor: MsPalette.surface,
      appBar: AppBar(
        toolbarHeight: 76,
        backgroundColor: MsPalette.surface,
        surfaceTintColor: Colors.transparent,
        elevation: 0,
        shape: const Border(bottom: BorderSide(color: MsPalette.border)),
        titleSpacing: 20,
        title: Row(
          children: [
            const SizedBox(
              width: 36,
              height: 36,
              child: Stack(
                alignment: Alignment.center,
                children: [
                  Icon(
                    Icons.add_box_outlined,
                    color: MsPalette.primary,
                    size: 34,
                  ),
                  Positioned(
                    right: 0,
                    bottom: 0,
                    child: Icon(
                      Icons.calendar_month_rounded,
                      color: MsPalette.primary,
                      size: 17,
                    ),
                  ),
                ],
              ),
            ),
            const SizedBox(width: 8),
            Expanded(
              child: Text(
                'MediSchedule',
                maxLines: 1,
                overflow: TextOverflow.ellipsis,
                style: textTheme.titleLarge?.copyWith(
                  color: MsPalette.primary,
                  fontSize: 22,
                  fontWeight: FontWeight.w700,
                ),
              ),
            ),
          ],
        ),
        actions: [
          if (!session.isAuthenticated)
            Padding(
              padding: const EdgeInsets.only(right: 14),
              child: Center(
                child: OutlinedButton.icon(
                  onPressed: () => context.push('/login'),
                  icon: const Icon(Icons.person_outline, size: 20),
                  label: const Text('Đăng nhập'),
                  style: OutlinedButton.styleFrom(
                    foregroundColor: MsPalette.primary,
                    backgroundColor: MsPalette.primaryTint,
                    side: const BorderSide(color: MsPalette.border),
                    padding: const EdgeInsets.symmetric(horizontal: 12),
                    minimumSize: const Size(0, 46),
                    textStyle: textTheme.labelLarge?.copyWith(
                      fontWeight: FontWeight.w600,
                    ),
                    shape: RoundedRectangleBorder(
                      borderRadius: BorderRadius.circular(24),
                    ),
                  ),
                ),
              ),
            )
          else ...[
            const MsNotificationBell(),
            const Padding(
              padding: EdgeInsets.only(right: 16),
              child: Center(
                child: MsStatusBadge(
                  label: 'Bệnh nhân',
                  tone: MsStatusTone.success,
                ),
              ),
            ),
          ],
        ],
      ),
      body: SafeArea(
        top: false,
        child: Column(
          children: [
            Expanded(
              child: RefreshIndicator(
                color: MsPalette.primary,
                backgroundColor: MsPalette.surface,
                onRefresh: () async {
                  ref.invalidate(specialtiesProvider);
                  await ref.read(specialtiesProvider.future);
                },
                child: CustomScrollView(
                  physics: const AlwaysScrollableScrollPhysics(),
                  slivers: [
                    SliverPadding(
                      padding: const EdgeInsets.fromLTRB(16, 16, 16, 20),
                      sliver: SliverList.list(
                        children: [
                          if (todayPass != null) ...[
                            TodayAppointmentBanner(pass: todayPass),
                            const SizedBox(height: 14),
                          ],
                          Container(
                            padding: const EdgeInsets.all(18),
                            decoration: BoxDecoration(
                              gradient: const LinearGradient(
                                begin: Alignment.topLeft,
                                end: Alignment.bottomRight,
                                colors: <Color>[
                                  MsPalette.primarySoft,
                                  MsPalette.primaryTint,
                                ],
                              ),
                              borderRadius: BorderRadius.circular(24),
                              border: Border.all(color: MsPalette.border),
                            ),
                            child: Column(
                              crossAxisAlignment: CrossAxisAlignment.start,
                              children: [
                                const MsStatusBadge(
                                  label: 'Trợ lý AI MediSchedule',
                                  tone: MsStatusTone.info,
                                  icon: Icons.health_and_safety_outlined,
                                ),
                                const SizedBox(height: 12),
                                Text(
                                  greetingTitle,
                                  style: textTheme.headlineSmall?.copyWith(
                                    fontSize: 25,
                                    fontWeight: FontWeight.w700,
                                  ),
                                ),
                                const SizedBox(height: 6),
                                Text(
                                  'Mô tả triệu chứng để nhận gợi ý chuyên khoa phù hợp',
                                  style: textTheme.bodyLarge?.copyWith(
                                    fontSize: 16,
                                    height: 1.45,
                                  ),
                                ),
                                const SizedBox(height: 16),
                                MsButton(
                                  label: 'Đặt lịch khám ngay',
                                  icon: Icons.calendar_today_outlined,
                                  fullWidth: true,
                                  onPressed: () => context.push('/booking'),
                                ),
                              ],
                            ),
                          ),
                          const SizedBox(height: 16),
                          Row(
                            children: List<Widget>.generate(
                              _quickPrompts.length * 2 - 1,
                              (index) => index.isOdd
                                  ? const SizedBox(width: 10)
                                  : _buildQuickAction(index ~/ 2),
                            ),
                          ),
                          const SizedBox(height: 28),
                          Row(
                            children: [
                              Expanded(
                                child: Text(
                                  'Chuyên khoa khám',
                                  maxLines: 1,
                                  overflow: TextOverflow.ellipsis,
                                  style: textTheme.titleLarge?.copyWith(
                                    fontWeight: FontWeight.w700,
                                  ),
                                ),
                              ),
                              TextButton.icon(
                                onPressed: () => _openAllSpecialtiesSheet(
                                  specialtiesAsync.asData?.value ??
                                      const <SpecialtyModel>[],
                                ),
                                icon: const Icon(
                                  Icons.arrow_forward_rounded,
                                  size: 18,
                                ),
                                label: const Text('Xem tất cả'),
                                iconAlignment: IconAlignment.end,
                                style: TextButton.styleFrom(
                                  padding: const EdgeInsets.symmetric(
                                    horizontal: 4,
                                  ),
                                  textStyle: textTheme.labelLarge?.copyWith(
                                    fontSize: 14,
                                    fontWeight: FontWeight.w600,
                                  ),
                                ),
                              ),
                            ],
                          ),
                          const SizedBox(height: 12),
                          _buildSpecialtiesSection(specialtiesAsync),
                        ],
                      ),
                    ),
                  ],
                ),
              ),
            ),
            _buildBottomComposer(),
          ],
        ),
      ),
    );
  }

  Widget _buildQuickAction(int index) {
    final prompt = _quickPrompts[index];
    return Expanded(
      child: Semantics(
        button: true,
        label: prompt,
        child: Material(
          color: MsPalette.surface,
          shape: RoundedRectangleBorder(
            borderRadius: BorderRadius.circular(20),
            side: BorderSide(color: MsPalette.border),
          ),
          child: InkWell(
            onTap: () => _openChat(prompt),
            borderRadius: BorderRadius.circular(20),
            child: SizedBox(
              height: 128,
              child: Padding(
                padding: const EdgeInsets.symmetric(horizontal: 6, vertical: 8),
                child: Column(
                  mainAxisAlignment: MainAxisAlignment.center,
                  children: [
                    Container(
                      width: 48,
                      height: 48,
                      decoration: const BoxDecoration(
                        color: MsPalette.primaryTint,
                        shape: BoxShape.circle,
                      ),
                      child: Icon(
                        _quickPromptIcons[index],
                        color: MsPalette.primary,
                        size: 26,
                      ),
                    ),
                    const SizedBox(height: 7),
                    Text(
                      prompt,
                      textAlign: TextAlign.center,
                      maxLines: 2,
                      overflow: TextOverflow.ellipsis,
                      style: Theme.of(context).textTheme.titleSmall?.copyWith(
                        color: MsPalette.ink,
                        fontWeight: FontWeight.w600,
                      ),
                    ),
                  ],
                ),
              ),
            ),
          ),
        ),
      ),
    );
  }

  Widget _buildSpecialtiesSection(
    AsyncValue<List<SpecialtyModel>> specialtiesAsync,
  ) {
    return specialtiesAsync.when(
      loading: () => LayoutBuilder(
        builder: (context, constraints) {
          final itemWidth = (constraints.maxWidth - 10) / 2;
          return Wrap(
            spacing: 10,
            runSpacing: 10,
            children: List<Widget>.generate(
              4,
              (_) => SizedBox(
                width: itemWidth,
                child: const MsSkeleton(height: 78),
              ),
            ),
          );
        },
      ),
      error: (err, _) {
        final apiError = MsApiError.from(err);
        return MsStateView.error(
          description: apiError.message,
          onAction: () => ref.invalidate(specialtiesProvider),
        );
      },
      data: (specialties) {
        if (specialties.isEmpty) {
          return MsStateView.empty(
            title: 'Chưa có chuyên khoa hoạt động',
            description: 'Hiện tại phòng khám chưa mở danh mục chuyên khoa trực tuyến. Vui lòng thử tải lại sau.',
            actionLabel: 'Tải lại',
            onAction: () => ref.invalidate(specialtiesProvider),
          );
        }

        const int pageSize = 4;
        final pageCount = (specialties.length / pageSize).ceil();
        final scale = MediaQuery.textScalerOf(context).scale(1.0).clamp(1.0, 1.45);
        final rowHeight = 84.0 * scale;
        final hasSecondRow = specialties.length > 2;
        final pagerHeight = hasSecondRow ? (rowHeight * 2 + 10) : rowHeight;

        return SizedBox(
          height: pagerHeight,
          child: ScrollConfiguration(
            behavior: ScrollConfiguration.of(context).copyWith(
              dragDevices: const <PointerDeviceKind>{
                PointerDeviceKind.touch,
                PointerDeviceKind.mouse,
                PointerDeviceKind.trackpad,
              },
            ),
            child: PageView.builder(
              controller: _specialtyPageController,
              itemCount: pageCount,
              itemBuilder: (context, pageIndex) {
                final start = pageIndex * pageSize;
                final end = (start + pageSize).clamp(0, specialties.length);
                final pageItems = specialties.sublist(start, end);

                return Column(
                  children: [
                    SizedBox(
                      height: rowHeight,
                      child: Row(
                        children: [
                          Expanded(
                            child: _buildSpecialtyCard(pageItems[0]),
                          ),
                          const SizedBox(width: 10),
                          Expanded(
                            child: pageItems.length > 1
                                ? _buildSpecialtyCard(pageItems[1])
                                : const SizedBox.shrink(),
                          ),
                        ],
                      ),
                    ),
                    if (hasSecondRow) ...[
                      const SizedBox(height: 10),
                      SizedBox(
                        height: rowHeight,
                        child: Row(
                          children: [
                            Expanded(
                              child: pageItems.length > 2
                                  ? _buildSpecialtyCard(pageItems[2])
                                  : const SizedBox.shrink(),
                            ),
                            const SizedBox(width: 10),
                            Expanded(
                              child: pageItems.length > 3
                                  ? _buildSpecialtyCard(pageItems[3])
                                  : const SizedBox.shrink(),
                            ),
                          ],
                        ),
                      ),
                    ],
                  ],
                );
              },
            ),
          ),
        );
      },
    );
  }

  Widget _buildSpecialtyCard(SpecialtyModel item) {
    final isSelected = _selectedSpecialtyId == item.id;
    return MsFlatCard(
      padding: const EdgeInsets.symmetric(horizontal: 12, vertical: 10),
      backgroundColor: isSelected ? MsPalette.primarySoft : MsPalette.surface,
      borderColor: isSelected ? MsPalette.primary : MsPalette.border,
      onTap: () => _selectSpecialty(item),
      child: Row(
        children: [
          Container(
            width: 44,
            height: 44,
            decoration: BoxDecoration(
              color: MsPalette.primarySoft,
              borderRadius: BorderRadius.circular(12),
              border: Border.all(color: MsPalette.border),
            ),
            child: const Icon(
              Icons.local_hospital_outlined,
              size: 22,
              color: MsPalette.primary,
            ),
          ),
          const SizedBox(width: 8),
          Expanded(
            child: Text(
              item.name,
              maxLines: 2,
              overflow: TextOverflow.ellipsis,
              style: Theme.of(context).textTheme.titleSmall?.copyWith(
                    fontSize: 14.5,
                    fontWeight: FontWeight.w600,
                  ),
            ),
          ),
          Icon(
            isSelected ? Icons.check_circle : Icons.chevron_right_outlined,
            size: 18,
            color: isSelected ? MsPalette.primary : MsPalette.inkSoft,
          ),
        ],
      ),
    );
  }

  Widget _buildBottomComposer() {
    return Container(
      padding: const EdgeInsets.fromLTRB(16, 8, 16, 12),
      color: MsPalette.surface,
      child: Material(
        color: MsPalette.surface,
        shape: StadiumBorder(
          side: BorderSide(color: MsPalette.border, width: 1.5),
        ),
        child: Padding(
          padding: const EdgeInsets.all(6),
          child: Row(
            children: [
              IconButton(
                tooltip: 'Đính kèm ảnh triệu chứng',
                onPressed: () =>
                    _showComingSoonNotice('Đính kèm ảnh triệu chứng'),
                icon: const Icon(Icons.add_rounded),
                color: MsPalette.inkSoft,
                constraints: const BoxConstraints.tightFor(
                  width: 48,
                  height: 48,
                ),
              ),
              Expanded(
                child: Semantics(
                  label: 'Mô tả triệu chứng',
                  textField: true,
                  child: TextField(
                    controller: _promptController,
                    textInputAction: TextInputAction.send,
                    onSubmitted: (_) => _submitPrompt(),
                    style: Theme.of(context).textTheme.bodyLarge,
                    decoration: const InputDecoration(
                      hintText: 'Nhập triệu chứng để hỏi Trợ lý...',
                      border: InputBorder.none,
                      enabledBorder: InputBorder.none,
                      focusedBorder: InputBorder.none,
                      isDense: true,
                      contentPadding: EdgeInsets.symmetric(vertical: 12),
                    ),
                  ),
                ),
              ),
              IconButton.filled(
                tooltip: 'Gửi triệu chứng',
                onPressed: _submitPrompt,
                icon: const Icon(Icons.send_rounded),
                style: IconButton.styleFrom(
                  backgroundColor: MsPalette.primary,
                  foregroundColor: MsPalette.onPrimary,
                  minimumSize: const Size(48, 48),
                  shape: const CircleBorder(),
                ),
              ),
            ],
          ),
        ),
      ),
    );
  }

  void _submitPrompt() {
    final text = _promptController.text.trim();
    if (text.isEmpty) {
      return;
    }
    _promptController.clear();
    _openChat(text);
  }
}

class AssistantChatScreen extends StatefulWidget {
  const AssistantChatScreen({super.key, this.initialPrompt = ''});

  final String initialPrompt;

  @override
  State<AssistantChatScreen> createState() => _AssistantChatScreenState();
}

class _AssistantChatScreenState extends State<AssistantChatScreen> {
  static const List<String> _quickReplies = <String>[
    'Có kèm sưng nhẹ',
    'Xem bác sĩ gợi ý',
  ];

  late final TextEditingController _messageController;
  final ScrollController _scrollController = ScrollController();
  final List<_ChatMessage> _messages = <_ChatMessage>[
    const _ChatMessage(
      text: 'Tôi bị đau nhức đầu gối mấy hôm nay, đi cầu thang hơi khó khăn.',
      isUser: true,
      time: '14:20',
    ),
    const _ChatMessage(
      text: 'Chào bạn, triệu chứng đau khớp gối khi lên xuống cầu thang thường liên quan đến nhóm bệnh lý Cơ xương khớp. Bạn nên đi khám sớm để bác sĩ kiểm tra.',
      isUser: false,
      time: '14:21',
      showSpecialty: true,
    ),
  ];

  @override
  void initState() {
    super.initState();
    _messageController = TextEditingController(text: widget.initialPrompt);
  }

  @override
  void dispose() {
    _messageController.dispose();
    _scrollController.dispose();
    super.dispose();
  }

  void _sendMessage() {
    final text = _messageController.text.trim();
    if (text.isEmpty) return;
    setState(() {
      _messages.add(
        _ChatMessage(
          text: text,
          isUser: true,
          time: TimeOfDay.now().format(context),
        ),
      );
      _messageController.clear();
    });
    WidgetsBinding.instance.addPostFrameCallback((_) {
      if (_scrollController.hasClients) {
        _scrollController.animateTo(
          _scrollController.position.maxScrollExtent,
          duration: const Duration(milliseconds: 240),
          curve: Curves.easeOut,
        );
      }
    });
  }

  void _startNewChat() {
    setState(() {
      _messages
        ..clear()
        ..add(
          _ChatMessage(
            text: 'Xin chào, tôi có thể giúp gì về sức khỏe của bạn?',
            isUser: false,
            time: TimeOfDay.now().format(context),
          ),
        );
      _messageController.clear();
    });
  }

  @override
  Widget build(BuildContext context) {
    final textTheme = Theme.of(context).textTheme;
    return Scaffold(
      backgroundColor: MsPalette.chatWall,
      appBar: AppBar(
        leading: IconButton(
          tooltip: 'Quay lại',
          onPressed: () => Navigator.of(context).pop(),
          icon: const Icon(Icons.arrow_back_rounded),
        ),
        titleSpacing: 0,
        title: Row(
          children: [
            const CircleAvatar(
              radius: 20,
              backgroundColor: MsPalette.primaryTint,
              child: Icon(Icons.auto_awesome, color: MsPalette.primary),
            ),
            const SizedBox(width: 10),
            Expanded(
              child: Column(
                crossAxisAlignment: CrossAxisAlignment.start,
                children: [
                  Text(
                    'Trợ lý AI MediSchedule',
                    maxLines: 1,
                    overflow: TextOverflow.ellipsis,
                    style: textTheme.titleSmall?.copyWith(
                      color: MsPalette.primary,
                      fontWeight: FontWeight.w700,
                    ),
                  ),
                  Row(
                    children: [
                      Container(
                        width: 8,
                        height: 8,
                        decoration: const BoxDecoration(
                          color: MsPalette.success,
                          shape: BoxShape.circle,
                        ),
                      ),
                      const SizedBox(width: 6),
                      Text('Đang hoạt động', style: textTheme.bodySmall),
                    ],
                  ),
                ],
              ),
            ),
          ],
        ),
        actions: [
          IconButton(
            tooltip: 'Cuộc trò chuyện mới',
            onPressed: _startNewChat,
            icon: const Icon(Icons.add_comment_outlined),
          ),
        ],
        backgroundColor: MsPalette.surface,
        surfaceTintColor: Colors.transparent,
        elevation: 0,
        shape: const Border(bottom: BorderSide(color: MsPalette.border)),
      ),
      body: SafeArea(
        top: false,
        child: Column(
          children: [
            Expanded(
              child: ListView.separated(
                controller: _scrollController,
                padding: const EdgeInsets.fromLTRB(16, 20, 16, 16),
                itemCount: _messages.length,
                separatorBuilder: (_, _) => const SizedBox(height: 18),
                itemBuilder: (context, index) =>
                    _buildMessage(context, _messages[index]),
              ),
            ),
            _buildQuickReplies(context),
            _buildChatComposer(context),
          ],
        ),
      ),
    );
  }

  Widget _buildMessage(BuildContext context, _ChatMessage message) {
    final textTheme = Theme.of(context).textTheme;
    if (message.isUser) {
      return Align(
        alignment: Alignment.centerRight,
        child: ConstrainedBox(
          constraints: const BoxConstraints(maxWidth: 310),
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.end,
            children: [
              Container(
                padding: const EdgeInsets.symmetric(
                  horizontal: 16,
                  vertical: 12,
                ),
                decoration: const BoxDecoration(
                  color: MsPalette.primary,
                  borderRadius: BorderRadius.only(
                    topLeft: Radius.circular(18),
                    topRight: Radius.circular(18),
                    bottomLeft: Radius.circular(18),
                    bottomRight: Radius.circular(4),
                  ),
                ),
                child: Text(
                  message.text,
                  style: textTheme.bodyMedium?.copyWith(
                    color: MsPalette.onPrimary,
                    height: 1.45,
                  ),
                ),
              ),
              const SizedBox(height: 4),
              Text(message.time, style: textTheme.labelSmall),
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
          child: Icon(Icons.auto_awesome, color: MsPalette.onPrimary, size: 18),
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
                    Text(
                      message.text,
                      style: textTheme.bodyMedium?.copyWith(height: 1.5),
                    ),
                    if (message.showSpecialty) ...[
                      const SizedBox(height: 12),
                      _buildRecommendationCard(context),
                    ],
                  ],
                ),
              ),
              const SizedBox(height: 4),
              Padding(
                padding: const EdgeInsets.only(left: 4),
                child: Text(message.time, style: textTheme.labelSmall),
              ),
            ],
          ),
        ),
      ],
    );
  }

  Widget _buildRecommendationCard(BuildContext context) {
    final textTheme = Theme.of(context).textTheme;
    return Container(
      padding: const EdgeInsets.all(12),
      decoration: BoxDecoration(
        color: MsPalette.primarySoft,
        borderRadius: BorderRadius.circular(14),
        border: Border.all(color: MsPalette.border),
      ),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Row(
            children: [
              Container(
                width: 44,
                height: 44,
                decoration: BoxDecoration(
                  color: MsPalette.primaryTint,
                  borderRadius: BorderRadius.circular(12),
                ),
                child: const Icon(
                  Icons.accessibility_new_rounded,
                  color: MsPalette.primary,
                ),
              ),
              const SizedBox(width: 10),
              Expanded(
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    Text(
                      'Khoa Cơ xương khớp',
                      style: textTheme.titleSmall?.copyWith(
                        fontWeight: FontWeight.w700,
                      ),
                    ),
                    Text(
                      'Khám & điều trị đau khớp gối',
                      style: textTheme.bodySmall,
                    ),
                  ],
                ),
              ),
            ],
          ),
          const SizedBox(height: 12),
          SizedBox(
            width: double.infinity,
            child: FilledButton.icon(
              onPressed: () => context.push('/booking'),
              icon: const Icon(Icons.calendar_month_outlined),
              label: const Text('Đặt lịch khám ngay'),
              style: FilledButton.styleFrom(
                minimumSize: const Size.fromHeight(48),
                backgroundColor: MsPalette.primary,
                foregroundColor: MsPalette.onPrimary,
              ),
            ),
          ),
        ],
      ),
    );
  }

  Widget _buildChatComposer(BuildContext context) {
    return Container(
      padding: const EdgeInsets.fromLTRB(16, 8, 16, 12),
      color: MsPalette.surface,
      child: Material(
        color: MsPalette.surface,
        shape: StadiumBorder(
          side: BorderSide(color: MsPalette.border, width: 1.5),
        ),
        child: Padding(
          padding: const EdgeInsets.all(6),
          child: Row(
            children: [
              IconButton(
                tooltip: 'Đính kèm ảnh',
                onPressed: () {},
                icon: const Icon(Icons.add_rounded),
              ),
              Expanded(
                child: TextField(
                  controller: _messageController,
                  textInputAction: TextInputAction.send,
                  onSubmitted: (_) => _sendMessage(),
                  decoration: const InputDecoration(
                    hintText: 'Nhập tin nhắn...',
                    border: InputBorder.none,
                    isDense: true,
                  ),
                ),
              ),
              IconButton.filled(
                tooltip: 'Gửi tin nhắn',
                onPressed: _sendMessage,
                icon: const Icon(Icons.send_rounded),
                style: IconButton.styleFrom(
                  backgroundColor: MsPalette.primary,
                  foregroundColor: MsPalette.onPrimary,
                  minimumSize: const Size(48, 48),
                  shape: const CircleBorder(),
                ),
              ),
            ],
          ),
        ),
      ),
    );
  }

  Widget _buildQuickReplies(BuildContext context) {
    return SizedBox(
      height: 48,
      child: ListView.separated(
        padding: const EdgeInsets.symmetric(horizontal: 16, vertical: 4),
        scrollDirection: Axis.horizontal,
        itemCount: _quickReplies.length,
        separatorBuilder: (_, _) => const SizedBox(width: 8),
        itemBuilder: (context, index) {
          final reply = _quickReplies[index];
          return ActionChip(
            label: Text(reply),
            backgroundColor: MsPalette.primaryTint,
            side: const BorderSide(color: MsPalette.border),
            labelStyle: Theme.of(context).textTheme.labelLarge
                ?.copyWith(color: MsPalette.primary),
            onPressed: () {
              setState(() {
                _messageController
                  ..text = reply
                  ..selection = TextSelection.collapsed(offset: reply.length);
              });
            },
          );
        },
      ),
    );
  }
}

class _ChatMessage {
  const _ChatMessage({
    required this.text,
    required this.isUser,
    required this.time,
    this.showSpecialty = false,
  });

  final String text;
  final bool isUser;
  final String time;
  final bool showSpecialty;
}

/// Bottom Sheet hiển thị đầy đủ toàn bộ danh sách chuyên khoa kèm ô tìm nhanh và nút xem đội ngũ bác sĩ.
class _AllSpecialtiesSheet extends StatefulWidget {
  const _AllSpecialtiesSheet({
    required this.specialties,
    required this.selectedSpecialtyId,
    required this.onSelectSpecialty,
    required this.onOpenDoctorsDirectory,
  });

  final List<SpecialtyModel> specialties;
  final int? selectedSpecialtyId;
  final ValueChanged<SpecialtyModel> onSelectSpecialty;
  final VoidCallback onOpenDoctorsDirectory;

  @override
  State<_AllSpecialtiesSheet> createState() => _AllSpecialtiesSheetState();
}

class _AllSpecialtiesSheetState extends State<_AllSpecialtiesSheet> {
  final TextEditingController _searchController = TextEditingController();
  String _query = '';

  @override
  void dispose() {
    _searchController.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    final textTheme = Theme.of(context).textTheme;
    final qLower = _query.toLowerCase();
    final filtered = widget.specialties
        .where((s) => qLower.isEmpty || s.name.toLowerCase().contains(qLower))
        .toList(growable: false);

    return FractionallySizedBox(
      heightFactor: 0.85,
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.stretch,
        children: [
          Padding(
            padding: const EdgeInsets.fromLTRB(20, 14, 12, 8),
            child: Row(
              children: [
                Expanded(
                  child: Text(
                    'Tất cả chuyên khoa (${widget.specialties.length})',
                    style: textTheme.titleLarge,
                  ),
                ),
                IconButton(
                  tooltip: 'Đóng',
                  constraints: const BoxConstraints(
                    minWidth: MsTheme.minTouchSize,
                    minHeight: MsTheme.minTouchSize,
                  ),
                  onPressed: () => Navigator.of(context).pop(),
                  icon: const Icon(Icons.close_rounded),
                ),
              ],
            ),
          ),
          Padding(
            padding: const EdgeInsets.symmetric(horizontal: 16),
            child: MsTextField(
              hintText: 'Tìm nhanh chuyên khoa...',
              controller: _searchController,
              prefixIcon: Icons.search_rounded,
              onChanged: (v) => setState(() => _query = v.trim()),
              suffixIcon: _query.isNotEmpty
                  ? IconButton(
                      tooltip: 'Xóa từ khóa',
                      onPressed: () {
                        _searchController.clear();
                        setState(() => _query = '');
                      },
                      icon: const Icon(Icons.clear_rounded, size: 18),
                    )
                  : null,
            ),
          ),
          const SizedBox(height: 12),
          Expanded(
            child: filtered.isEmpty
                ? Padding(
                    padding: const EdgeInsets.all(16),
                    child: MsStateView.empty(
                      title: 'Không tìm thấy chuyên khoa',
                      description:
                          'Thử nhập từ khóa khác hoặc xem danh sách bác sĩ đang trực.',
                    ),
                  )
                : SingleChildScrollView(
                    padding: const EdgeInsets.fromLTRB(16, 4, 16, 16),
                    child: LayoutBuilder(
                      builder: (context, constraints) {
                        final itemWidth = (constraints.maxWidth - 10) / 2;
                        return Wrap(
                          spacing: 10,
                          runSpacing: 10,
                          children: filtered.map((item) {
                            final selected =
                                widget.selectedSpecialtyId == item.id;
                            return SizedBox(
                              width: itemWidth,
                              child: MsFlatCard(
                                padding: const EdgeInsets.all(12),
                                backgroundColor: selected
                                    ? MsPalette.primarySoft
                                    : MsPalette.surface,
                                borderColor: selected
                                    ? MsPalette.primary
                                    : MsPalette.border,
                                onTap: () => widget.onSelectSpecialty(item),
                                child: Row(
                                  children: [
                                    Container(
                                      width: 40,
                                      height: 40,
                                      decoration: BoxDecoration(
                                        color: MsPalette.primarySoft,
                                        borderRadius: BorderRadius.circular(10),
                                        border: Border.all(
                                          color: MsPalette.border,
                                        ),
                                      ),
                                      child: const Icon(
                                        Icons.local_hospital_outlined,
                                        size: 20,
                                        color: MsPalette.primary,
                                      ),
                                    ),
                                    const SizedBox(width: 8),
                                    Expanded(
                                      child: Text(
                                        item.name,
                                        maxLines: 2,
                                        overflow: TextOverflow.ellipsis,
                                        style: textTheme.titleSmall?.copyWith(
                                          fontWeight: FontWeight.w600,
                                        ),
                                      ),
                                    ),
                                  ],
                                ),
                              ),
                            );
                          }).toList(growable: false),
                        );
                      },
                    ),
                  ),
          ),
          Container(
            padding: const EdgeInsets.fromLTRB(16, 10, 16, 16),
            decoration: const BoxDecoration(
              color: MsPalette.surface,
              border: Border(top: BorderSide(color: MsPalette.border)),
            ),
            child: MsButton(
              label: 'Xem đội ngũ bác sĩ theo chuyên khoa',
              variant: MsButtonVariant.secondary,
              icon: Icons.medical_services_outlined,
              fullWidth: true,
              onPressed: widget.onOpenDoctorsDirectory,
            ),
          ),
        ],
      ),
    );
  }
}
