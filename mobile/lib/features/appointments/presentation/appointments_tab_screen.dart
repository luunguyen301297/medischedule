import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';

import '../../../core/network/api_error.dart';
import '../../../core/theme/ms_palette.dart';
import '../../../core/theme/ms_status_tokens.dart';
import '../../../core/theme/ms_theme.dart';
import '../../../core/utils/clinic_date_utils.dart';
import '../../../shared/widgets/ms_widgets.dart';
import '../../assistant/models/specialty_model.dart';
import '../../assistant/state/specialties_provider.dart';
import '../../auth/state/auth_session_notifier.dart';
import '../../booking/models/booking_models.dart';
import '../../booking/state/booking_providers.dart';
import '../../notifications/presentation/ms_notification_bell.dart';
import '../data/appointments_repository.dart';
import '../models/appointment_models.dart';
import '../state/appointments_providers.dart';
import 'qr_pass_sheet.dart';

/// Tab 2: Quản lý "Lịch hẹn của tôi" (`AC-05`, `AC-10`..`AC-16`).
class AppointmentsTabScreen extends ConsumerStatefulWidget {
  const AppointmentsTabScreen({super.key});

  @override
  ConsumerState<AppointmentsTabScreen> createState() =>
      _AppointmentsTabScreenState();
}

class _AppointmentsTabScreenState extends ConsumerState<AppointmentsTabScreen> {
  String _selectedPersonKey = 'ALL';
  bool _showHistory = false;

  MsStatusTone _toneForStatus(String status) {
    return switch (status) {
      'BOOKED' || 'CHECKED_IN' => MsStatusTone.info,
      'IN_PROGRESS' => MsStatusTone.warning,
      'DONE' => MsStatusTone.success,
      'CANCELLED' || 'NO_SHOW' => MsStatusTone.error,
      _ => MsStatusTone.info,
    };
  }

  void _openCancelSheet(MyAppointmentModel item, int cancelBeforeHours) {
    showModalBottomSheet<void>(
      context: context,
      isScrollControlled: true,
      useSafeArea: true,
      backgroundColor: MsPalette.surface,
      shape: const RoundedRectangleBorder(
        borderRadius: BorderRadius.vertical(top: Radius.circular(16)),
        side: BorderSide(color: MsPalette.border),
      ),
      builder: (_) => _CancelAppointmentSheet(
        appointment: item,
        cancelBeforeHours: cancelBeforeHours,
      ),
    );
  }

  void _openRescheduleSheet(MyAppointmentModel item) {
    showModalBottomSheet<void>(
      context: context,
      isScrollControlled: true,
      useSafeArea: true,
      backgroundColor: MsPalette.surface,
      shape: const RoundedRectangleBorder(
        borderRadius: BorderRadius.vertical(top: Radius.circular(16)),
        side: BorderSide(color: MsPalette.border),
      ),
      builder: (_) => _RescheduleAppointmentSheet(appointment: item),
    );
  }

  @override
  Widget build(BuildContext context) {
    final session = ref.watch(authSessionProvider);
    final todayPass = ref.watch(todayActivePassProvider);
    final guestPass = ref.watch(recentGuestPassProvider);

    return Scaffold(
      appBar: AppBar(
        title: const Text('Lịch hẹn'),
        actions: [
          if (session.isAuthenticated) ...[
            TextButton.icon(
              onPressed: () => context.push('/booking'),
              icon: const Icon(Icons.add_rounded, size: 20),
              label: const Text('Đặt lịch'),
            ),
            const MsNotificationBell(),
            const SizedBox(width: 4),
          ],
        ],
      ),
      body: SafeArea(
        child: !session.isAuthenticated
            ? _buildGuestView(context, guestPass)
            : _buildPatientView(context, todayPass),
      ),
    );
  }

  Widget _buildGuestView(BuildContext context, QrPassData? guestPass) {
    final textTheme = Theme.of(context).textTheme;
    return CustomScrollView(
      slivers: [
        SliverPadding(
          padding: const EdgeInsets.all(16),
          sliver: SliverList.list(
            children: [
              if (guestPass != null) ...[
                MsFlatCard(
                  backgroundColor: MsPalette.primarySoft,
                  borderColor: MsPalette.primary,
                  child: Column(
                    crossAxisAlignment: CrossAxisAlignment.start,
                    children: [
                      const MsStatusBadge(
                        label: 'Phiếu hẹn vừa đặt trên thiết bị này',
                        tone: MsStatusTone.success,
                      ),
                      const SizedBox(height: 10),
                      Text(
                        '${guestPass.bookingCode} · ${guestPass.patientName}',
                        style: textTheme.titleMedium,
                      ),
                      const SizedBox(height: 4),
                      Text(
                        '${ClinicDateUtils.formatFullDate(guestPass.visitDate)}'
                        '${guestPass.workShiftName != null ? " · Buổi ${guestPass.workShiftName}" : ""}',
                        style: textTheme.bodyMedium,
                      ),
                      const SizedBox(height: 12),
                      MsButton(
                        label: 'Mở Mã QR Check-in',
                        icon: Icons.qr_code_2_rounded,
                        fullWidth: true,
                        onPressed: () => showQrPassSheet(context, guestPass),
                      ),
                    ],
                  ),
                ),
                const SizedBox(height: 16),
              ],
              MsFlatCard(
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    Container(
                      width: 48,
                      height: 48,
                      decoration: BoxDecoration(
                        color: MsPalette.primarySoft,
                        borderRadius: BorderRadius.circular(12),
                        border: Border.all(color: MsPalette.border),
                      ),
                      child: const Icon(
                        Icons.event_available_outlined,
                        color: MsPalette.primary,
                      ),
                    ),
                    const SizedBox(height: 12),
                    Text(
                      'Đăng nhập để quản lý lịch hẹn',
                      style: textTheme.titleLarge,
                    ),
                    const SizedBox(height: 6),
                    Text(
                      'Xem danh sách lịch hẹn của bạn và người thân, theo dõi số thứ tự phòng khám, tự đổi lịch (tối đa 2 lần) hoặc hủy lịch trực tuyến.',
                      style: textTheme.bodyMedium,
                    ),
                    const SizedBox(height: 16),
                    MsButton(
                      label: 'Đăng nhập / Đăng ký tài khoản',
                      icon: Icons.login_outlined,
                      fullWidth: true,
                      onPressed: () => context.push('/login'),
                    ),
                    const SizedBox(height: 10),
                    MsButton(
                      label: 'Đặt lịch nhanh không cần tài khoản',
                      variant: MsButtonVariant.secondary,
                      icon: Icons.calendar_today_outlined,
                      fullWidth: true,
                      onPressed: () => context.push('/booking'),
                    ),
                  ],
                ),
              ),
            ],
          ),
        ),
      ],
    );
  }

  Widget _buildPatientView(BuildContext context, QrPassData? todayPass) {
    final appointmentsAsync = ref.watch(myAppointmentsProvider);

    return RefreshIndicator(
      color: MsPalette.primary,
      backgroundColor: MsPalette.surface,
      onRefresh: () async {
        ref.invalidate(myAppointmentsProvider);
        await ref.read(myAppointmentsProvider.future);
      },
      child: appointmentsAsync.when(
        loading: () => ListView.separated(
          padding: const EdgeInsets.all(16),
          itemCount: 3,
          separatorBuilder: (_, _) => const SizedBox(height: 12),
          itemBuilder: (_, _) => const MsSkeleton(height: 148),
        ),
        error: (err, _) => ListView(
          padding: const EdgeInsets.all(16),
          children: [
            MsStateView.error(
              description: MsApiError.from(err).message,
              onAction: () => ref.invalidate(myAppointmentsProvider),
            ),
          ],
        ),
        data: (data) {
          final response = data ??
              const MyAppointmentsResponse(
                cancelBeforeHours: 4,
                people: <MyPersonModel>[],
                items: <MyAppointmentModel>[],
              );

          if (_selectedPersonKey != 'ALL' &&
              !response.people.any((p) => p.key == _selectedPersonKey)) {
            _selectedPersonKey = 'ALL';
          }

          final byPerson = _selectedPersonKey == 'ALL'
              ? response.items
              : response.items
                  .where((e) => e.personKey == _selectedPersonKey)
                  .toList(growable: false);

          final upcoming =
              byPerson.where((e) => e.isUpcoming).toList(growable: false);
          final history =
              byPerson.where((e) => !e.isUpcoming).toList(growable: false);
          final visibleItems = _showHistory ? history : upcoming;

          return CustomScrollView(
            physics: const AlwaysScrollableScrollPhysics(),
            slivers: [
              SliverPadding(
                padding: const EdgeInsets.fromLTRB(16, 14, 16, 8),
                sliver: SliverList.list(
                  children: [
                    if (todayPass != null) ...[
                      TodayAppointmentBanner(pass: todayPass),
                      const SizedBox(height: 14),
                    ],
                    if (response.people.length > 1) ...[
                      SingleChildScrollView(
                        scrollDirection: Axis.horizontal,
                        child: Row(
                          children: [
                            MsSelectChip(
                              label: 'Tất cả (${response.items.length})',
                              selected: _selectedPersonKey == 'ALL',
                              onTap: () =>
                                  setState(() => _selectedPersonKey = 'ALL'),
                            ),
                            for (final p in response.people) ...[
                              const SizedBox(width: 8),
                              MsSelectChip(
                                label: p.forSelf
                                    ? '${p.fullName} (Bản thân)'
                                    : p.fullName,
                                selected: _selectedPersonKey == p.key,
                                onTap: () =>
                                    setState(() => _selectedPersonKey = p.key),
                              ),
                            ],
                          ],
                        ),
                      ),
                      const SizedBox(height: 12),
                    ],
                    Row(
                      children: [
                        Expanded(
                          child: MsSelectChip(
                            label: 'Sắp tới (${upcoming.length})',
                            icon: Icons.upcoming_outlined,
                            selected: !_showHistory,
                            onTap: () => setState(() => _showHistory = false),
                          ),
                        ),
                        const SizedBox(width: 10),
                        Expanded(
                          child: MsSelectChip(
                            label: 'Lịch sử (${history.length})',
                            icon: Icons.history_rounded,
                            selected: _showHistory,
                            onTap: () => setState(() => _showHistory = true),
                          ),
                        ),
                      ],
                    ),
                  ],
                ),
              ),
              if (visibleItems.isEmpty)
                SliverPadding(
                  padding: const EdgeInsets.all(16),
                  sliver: SliverToBoxAdapter(
                    child: MsStateView.empty(
                      title: _showHistory
                          ? 'Chưa có lịch sử lượt khám'
                          : 'Bạn chưa có lịch hẹn sắp tới',
                      description: _showHistory
                          ? 'Các lịch hẹn đã khám xong hoặc đã hủy sẽ được lưu tại đây.'
                          : 'Đặt lịch trước để chọn bác sĩ chuyên khoa và nhận mã QR tiếp đón nhanh tại quầy.',
                      actionLabel: _showHistory ? null : 'Đặt lịch khám ngay',
                      onAction:
                          _showHistory ? null : () => context.push('/booking'),
                    ),
                  ),
                )
              else
                SliverPadding(
                  padding: const EdgeInsets.fromLTRB(16, 8, 16, 24),
                  sliver: SliverList.separated(
                    itemCount: visibleItems.length,
                    separatorBuilder: (_, _) => const SizedBox(height: 12),
                    itemBuilder: (context, index) {
                      final item = visibleItems[index];
                      return _buildAppointmentCard(
                        context,
                        item,
                        response.cancelBeforeHours,
                      );
                    },
                  ),
                ),
            ],
          );
        },
      ),
    );
  }

  Widget _buildAppointmentCard(
    BuildContext context,
    MyAppointmentModel item,
    int cancelBeforeHours,
  ) {
    final textTheme = Theme.of(context).textTheme;
    final reminderState = ref.watch(appointmentReminderProvider);
    final timeHhMm = item.expectedTimeHhMm;
    final hasScheduledReminder = reminderState.hasReminderFor(item.bookingCode);

    return MsFlatCard(
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Wrap(
            spacing: 8,
            runSpacing: 6,
            crossAxisAlignment: WrapCrossAlignment.center,
            children: [
              MsStatusBadge(
                label: item.statusLabelVi,
                tone: _toneForStatus(item.status),
              ),
              if (!item.forSelf)
                const MsStatusBadge(
                  label: 'Đặt hộ',
                  tone: MsStatusTone.info,
                  icon: Icons.family_restroom_outlined,
                ),
              if (item.queueNumber != null)
                MsStatusBadge(
                  label: 'STT ${item.queueNumber}',
                  tone: MsStatusTone.success,
                  icon: Icons.confirmation_number_outlined,
                ),
            ],
          ),
          const SizedBox(height: 10),
          Row(
            children: [
              Expanded(
                child: Text(
                  item.patientName,
                  style: textTheme.titleMedium,
                ),
              ),
              Text(
                item.bookingCode,
                style: textTheme.labelLarge?.copyWith(
                  color: MsPalette.primary,
                  fontWeight: FontWeight.w700,
                ),
              ),
            ],
          ),
          const SizedBox(height: 6),
          Text(
            '${ClinicDateUtils.formatFullDate(item.visitDate)}'
            '${item.workShiftName != null ? " · Buổi ${item.workShiftName}" : ""}'
            '${timeHhMm != null ? " ($timeHhMm)" : ""}',
            style: textTheme.bodyLarge?.copyWith(fontWeight: FontWeight.w600),
          ),
          const SizedBox(height: 4),
          Text(
            <String>[
              item.specialtyName ?? 'Chưa chọn chuyên khoa',
              item.doctorName ?? 'Phòng khám xếp bác sĩ khi check-in',
              if (item.roomName != null && item.roomName!.isNotEmpty)
                item.roomName!,
            ].join(' · '),
            style: textTheme.bodyMedium,
          ),
          if (item.designated &&
              item.designationFee != null &&
              item.designationFee! > 0) ...[
            const SizedBox(height: 4),
            Text(
              'Phụ phí chỉ định: ${ClinicDateUtils.formatVnd(item.designationFee!)}',
              style: textTheme.bodySmall?.copyWith(color: MsPalette.primary),
            ),
          ],
          if (hasScheduledReminder && item.isUpcoming) ...[
            const SizedBox(height: 6),
            Row(
              children: [
                const Icon(
                  Icons.alarm_on_outlined,
                  size: 16,
                  color: MsPalette.primary,
                ),
                const SizedBox(width: 6),
                Expanded(
                  child: Text(
                    'Đã bật nhắc giờ hẹn (trước 24h & 2h)',
                    style: textTheme.bodySmall?.copyWith(
                      color: MsPalette.primary,
                    ),
                  ),
                ),
              ],
            ),
          ],
          if (item.status == 'CANCELLED' &&
              item.cancelReason != null &&
              item.cancelReason!.isNotEmpty) ...[
            const SizedBox(height: 6),
            Text(
              'Lý do hủy: ${item.cancelReason}',
              style: textTheme.bodySmall?.copyWith(color: MsPalette.error),
            ),
          ],
          if (item.status == 'BOOKED' &&
              (!item.cancellable || !item.reschedulable)) ...[
            const SizedBox(height: 8),
            Text(
              !item.cancellable
                  ? 'Đã qua hạn tự hủy/đổi trực tuyến (trước giờ khám $cancelBeforeHours giờ).'
                  : 'Đã sử dụng hết $kMaxReschedules/$kMaxReschedules lượt đổi lịch cho phép.',
              style: textTheme.bodySmall,
            ),
          ],
          if (item.isUpcoming) ...[
            const SizedBox(height: 14),
            Wrap(
              spacing: 8,
              runSpacing: 8,
              children: [
                MsButton(
                  label: 'Mã QR Check-in',
                  icon: Icons.qr_code_2_rounded,
                  onPressed: () => showQrPassSheet(context, item.toQrPassData()),
                ),
                if (item.reschedulable)
                  MsButton(
                    label:
                        'Đổi lịch (còn ${item.remainingReschedules}/$kMaxReschedules)',
                    variant: MsButtonVariant.secondary,
                    icon: Icons.edit_calendar_outlined,
                    onPressed: () => _openRescheduleSheet(item),
                  ),
                if (item.cancellable)
                  MsButton(
                    label: 'Hủy lịch',
                    variant: MsButtonVariant.danger,
                    icon: Icons.cancel_outlined,
                    onPressed: () =>
                        _openCancelSheet(item, cancelBeforeHours),
                  ),
              ],
            ),
          ],
        ],
      ),
    );
  }
}

/// Bottom Sheet Tự hủy lịch hẹn (`AC-11`).
class _CancelAppointmentSheet extends ConsumerStatefulWidget {
  const _CancelAppointmentSheet({
    required this.appointment,
    required this.cancelBeforeHours,
  });

  final MyAppointmentModel appointment;
  final int cancelBeforeHours;

  @override
  ConsumerState<_CancelAppointmentSheet> createState() =>
      _CancelAppointmentSheetState();
}

class _CancelAppointmentSheetState
    extends ConsumerState<_CancelAppointmentSheet> {
  static const List<String> _reasonSuggestions = <String>[
    'Bận công việc đột xuất',
    'Triệu chứng đã thuyên giảm',
    'Muốn đặt lại sang ngày khác',
  ];

  final TextEditingController _reasonController = TextEditingController();
  bool _isSubmitting = false;
  String? _errorText;

  @override
  void dispose() {
    _reasonController.dispose();
    super.dispose();
  }

  Future<void> _confirmCancel() async {
    final reason = _reasonController.text.trim();
    if (reason.isEmpty) {
      setState(() => _errorText = 'Vui lòng nhập lý do hủy lịch hẹn.');
      return;
    }

    setState(() {
      _isSubmitting = true;
      _errorText = null;
    });

    try {
      await ref.read(appointmentsRepositoryProvider).cancelAppointment(
            id: widget.appointment.id,
            reason: reason,
          );
      ref
          .read(appointmentReminderProvider.notifier)
          .removeByBookingCode(widget.appointment.bookingCode);
      ref.invalidate(myAppointmentsProvider);
      if (!mounted) return;
      Navigator.of(context).pop();
      ScaffoldMessenger.of(context)
        ..hideCurrentSnackBar()
        ..showSnackBar(
          SnackBar(
            content: Text(
              'Đã hủy lịch hẹn ${widget.appointment.bookingCode}.',
            ),
          ),
        );
    } catch (err) {
      if (!mounted) return;
      setState(() => _errorText = MsApiError.from(err).message);
    } finally {
      if (mounted) {
        setState(() => _isSubmitting = false);
      }
    }
  }

  @override
  Widget build(BuildContext context) {
    final a = widget.appointment;
    return Padding(
      padding: EdgeInsets.only(
        bottom: MediaQuery.of(context).viewInsets.bottom,
      ),
      child: SingleChildScrollView(
        padding: const EdgeInsets.fromLTRB(20, 14, 20, 24),
        child: Column(
          mainAxisSize: MainAxisSize.min,
          crossAxisAlignment: CrossAxisAlignment.stretch,
          children: [
            Row(
              children: [
                Expanded(
                  child: Text(
                    'Hủy lịch hẹn ${a.bookingCode}',
                    style: Theme.of(context).textTheme.titleLarge,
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
            Text(
              '${a.patientName} · ${ClinicDateUtils.formatFullDate(a.visitDate)}'
              ' (Quy định hủy trước ${widget.cancelBeforeHours} giờ)',
              style: Theme.of(context).textTheme.bodyMedium,
            ),
            const SizedBox(height: 14),
            MsTextField(
              label: 'Lý do hủy lịch *',
              hintText: 'Nhập lý do hủy lịch hẹn...',
              controller: _reasonController,
              maxLines: 2,
              errorText: _errorText,
            ),
            const SizedBox(height: 10),
            Wrap(
              spacing: 8,
              runSpacing: 8,
              children: _reasonSuggestions.map((r) {
                return ActionChip(
                  label: Text(r),
                  backgroundColor: MsPalette.primaryTint,
                  side: const BorderSide(color: MsPalette.border),
                  onPressed: () => setState(() {
                    _reasonController.text = r;
                    _errorText = null;
                  }),
                );
              }).toList(growable: false),
            ),
            const SizedBox(height: 18),
            MsButton(
              label: 'Xác nhận hủy lịch',
              variant: MsButtonVariant.danger,
              icon: Icons.cancel_outlined,
              fullWidth: true,
              isLoading: _isSubmitting,
              onPressed: _confirmCancel,
            ),
          ],
        ),
      ),
    );
  }
}

/// Bottom Sheet Tự đổi lịch hẹn tối đa 2 lần, có khóa cặp `ngày + buổi` cũ
/// và bảo vệ bác sĩ chỉ định khi không trực ở buổi mới (`AC-12`).
class _RescheduleAppointmentSheet extends ConsumerStatefulWidget {
  const _RescheduleAppointmentSheet({required this.appointment});

  final MyAppointmentModel appointment;

  @override
  ConsumerState<_RescheduleAppointmentSheet> createState() =>
      _RescheduleAppointmentSheetState();
}

class _RescheduleAppointmentSheetState
    extends ConsumerState<_RescheduleAppointmentSheet> {
  late String _selectedDate;
  int? _selectedShiftId;
  int? _selectedSpecialtyId;
  int? _selectedDoctorUserId;
  bool _isSubmitting = false;
  String? _errorMessage;

  @override
  void initState() {
    super.initState();
    final a = widget.appointment;
    final today = ClinicDateUtils.todayIso();
    _selectedDate = a.visitDate.compareTo(today) < 0 ? today : a.visitDate;
    // Khớp RescheduleDialog.tsx: không chọn sẵn buổi cũ ở ngày cũ để buộc chọn buổi/ngày mới
    _selectedShiftId = null;
    _selectedSpecialtyId = a.specialtyId;
    _selectedDoctorUserId = a.doctorUserId;
  }

  Future<void> _submit() async {
    if (_selectedShiftId == null) {
      setState(() => _errorMessage = 'Vui lòng chọn buổi khám mới.');
      return;
    }

    setState(() {
      _isSubmitting = true;
      _errorMessage = null;
    });

    try {
      final updated =
          await ref.read(appointmentsRepositoryProvider).rescheduleAppointment(
                id: widget.appointment.id,
                date: _selectedDate,
                workShiftId: _selectedShiftId!,
                specialtyId: _selectedSpecialtyId,
                doctorUserId: _selectedDoctorUserId,
              );
      ref
          .read(appointmentReminderProvider.notifier)
          .scheduleForPass(updated.toQrPassData());
      ref.invalidate(myAppointmentsProvider);
      if (!mounted) return;
      Navigator.of(context).pop();
      ScaffoldMessenger.of(context)
        ..hideCurrentSnackBar()
        ..showSnackBar(
          SnackBar(
            content: Text(
              'Đã đổi lịch ${updated.bookingCode} sang ${ClinicDateUtils.formatDmy(updated.visitDate)}'
              '${updated.workShiftName != null ? " · Buổi ${updated.workShiftName}" : ""}.',
            ),
          ),
        );
    } catch (err) {
      if (!mounted) return;
      setState(() => _errorMessage = MsApiError.from(err).message);
    } finally {
      if (mounted) {
        setState(() => _isSubmitting = false);
      }
    }
  }

  @override
  Widget build(BuildContext context) {
    final a = widget.appointment;
    final tokens = MsStatusTokens.of(context);
    final shifts =
        ref.watch(bookingShiftsProvider).asData?.value ??
            const <BookingShiftModel>[];
    final specialties =
        ref.watch(specialtiesProvider).asData?.value ??
            const <SpecialtyModel>[];
    final fees =
        ref.watch(designationFeesProvider).asData?.value ??
            const <DesignationFeeModel>[];

    final doctorsAsync = _selectedShiftId != null
        ? ref.watch(
            bookingDoctorsProvider(
              BookingDoctorsQuery(
                date: _selectedDate,
                shiftId: _selectedShiftId!,
                specialtyId: _selectedSpecialtyId,
              ),
            ),
          )
        : null;

    final doctors =
        doctorsAsync?.asData?.value ?? const <BookingDoctorModel>[];
    final doctorLoading =
        _selectedDoctorUserId != null && (doctorsAsync?.isLoading ?? false);
    final doctorMissing = _selectedDoctorUserId != null &&
        _selectedShiftId != null &&
        !doctorLoading &&
        (doctorsAsync?.hasValue ?? false) &&
        !doctors.any((d) => d.userId == _selectedDoctorUserId);

    final missingDoctorName =
        (_selectedDoctorUserId == a.doctorUserId && a.doctorName != null)
            ? a.doctorName!
            : 'Bác sĩ đã chọn';

    num newFee = 0;
    if (_selectedDoctorUserId != null) {
      BookingDoctorModel? doc;
      for (final d in doctors) {
        if (d.userId == _selectedDoctorUserId) {
          doc = d;
          break;
        }
      }
      final specId = doc?.specialtyId ?? _selectedSpecialtyId;
      for (final f in fees) {
        if (f.specialtyId == specId) {
          newFee = f.fee;
          break;
        }
      }
    }

    final today =
        ClinicDateUtils.tryParseIsoDate(ClinicDateUtils.todayIso()) ??
            DateTime.now();

    return Padding(
      padding: EdgeInsets.only(
        bottom: MediaQuery.of(context).viewInsets.bottom,
      ),
      child: SingleChildScrollView(
        padding: const EdgeInsets.fromLTRB(20, 14, 20, 24),
        child: Column(
          mainAxisSize: MainAxisSize.min,
          crossAxisAlignment: CrossAxisAlignment.stretch,
          children: [
            Row(
              children: [
                Expanded(
                  child: Text(
                    'Đổi lịch hẹn (${a.remainingReschedules}/$kMaxReschedules lượt còn lại)',
                    style: Theme.of(context).textTheme.titleLarge,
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
            const SizedBox(height: 6),
            MsFlatCard(
              backgroundColor: MsPalette.primaryTint,
              padding: const EdgeInsets.all(12),
              child: Text(
                'Lịch hiện tại: ${ClinicDateUtils.formatFullDate(a.visitDate)}'
                '${a.workShiftName != null ? " · Buổi ${a.workShiftName}" : ""}'
                '${a.doctorName != null ? " · ${a.doctorName}" : ""}',
                style: Theme.of(context).textTheme.bodyMedium,
              ),
            ),
            const SizedBox(height: 14),
            if (_errorMessage != null) ...[
              MsFlatCard(
                borderColor: MsPalette.error,
                padding: const EdgeInsets.all(12),
                child: Text(
                  _errorMessage!,
                  style: const TextStyle(color: MsPalette.error),
                ),
              ),
              const SizedBox(height: 12),
            ],
            Text(
              'Chọn ngày khám mới',
              style: Theme.of(context).textTheme.titleSmall,
            ),
            const SizedBox(height: 8),
            SingleChildScrollView(
              scrollDirection: Axis.horizontal,
              child: Row(
                children: List<Widget>.generate(14, (i) {
                  final d = today.add(Duration(days: i));
                  final iso = ClinicDateUtils.toIsoDate(d);
                  return Padding(
                    padding: EdgeInsets.only(right: i == 13 ? 0 : 8),
                    child: MsSelectChip(
                      label:
                          '${ClinicDateUtils.shortWeekday(d)} ${d.day}/${d.month}',
                      selected: _selectedDate == iso,
                      onTap: () {
                        setState(() {
                          _selectedDate = iso;
                          if (iso == a.visitDate &&
                              _selectedShiftId == a.workShiftId) {
                            _selectedShiftId = null;
                          }
                        });
                      },
                    ),
                  );
                }),
              ),
            ),
            const SizedBox(height: 14),
            Text(
              'Chọn buổi khám mới',
              style: Theme.of(context).textTheme.titleSmall,
            ),
            const SizedBox(height: 8),
            Wrap(
              spacing: 8,
              runSpacing: 8,
              children: shifts.map((s) {
                final blockedSameSlot =
                    _selectedDate == a.visitDate && a.workShiftId == s.id;
                return MsSelectChip(
                  label: blockedSameSlot
                      ? '${s.name} (Lịch hiện tại)'
                      : '${s.name} (${s.timeRangeLabel})',
                  enabled: !blockedSameSlot,
                  selected: _selectedShiftId == s.id,
                  onTap: () => setState(() => _selectedShiftId = s.id),
                );
              }).toList(growable: false),
            ),
            if (specialties.isNotEmpty) ...[
              const SizedBox(height: 14),
              Text(
                'Chuyên khoa',
                style: Theme.of(context).textTheme.titleSmall,
              ),
              const SizedBox(height: 8),
              SingleChildScrollView(
                scrollDirection: Axis.horizontal,
                child: Row(
                  children: [
                    MsSelectChip(
                      label: 'Chưa chọn khoa',
                      selected: _selectedSpecialtyId == null,
                      onTap: () =>
                          setState(() => _selectedSpecialtyId = null),
                    ),
                    for (final sp in specialties) ...[
                      const SizedBox(width: 8),
                      MsSelectChip(
                        label: sp.name,
                        selected: _selectedSpecialtyId == sp.id,
                        onTap: () =>
                            setState(() => _selectedSpecialtyId = sp.id),
                      ),
                    ],
                  ],
                ),
              ),
            ],
            if (_selectedShiftId != null) ...[
              const SizedBox(height: 14),
              Text(
                'Bác sĩ khám',
                style: Theme.of(context).textTheme.titleSmall,
              ),
              const SizedBox(height: 8),
              if (doctorMissing) ...[
                MsFlatCard(
                  backgroundColor: tokens.warningSoft,
                  borderColor: tokens.warning,
                  padding: const EdgeInsets.all(12),
                  child: Row(
                    crossAxisAlignment: CrossAxisAlignment.start,
                    children: [
                      Icon(
                        Icons.warning_amber_rounded,
                        color: tokens.warning,
                        size: 20,
                      ),
                      const SizedBox(width: 8),
                      Expanded(
                        child: Text(
                          '$missingDoctorName không trực hoặc đã kín lịch ở buổi mới. '
                          'Vui lòng chọn bác sĩ khác hoặc chọn "Phòng khám sắp xếp" bên dưới để tiếp tục.',
                          style: Theme.of(context)
                              .textTheme
                              .bodyMedium
                              ?.copyWith(color: MsPalette.ink),
                        ),
                      ),
                    ],
                  ),
                ),
                const SizedBox(height: 10),
              ],
              Wrap(
                spacing: 8,
                runSpacing: 8,
                children: [
                  MsSelectChip(
                    label: 'Phòng khám sắp xếp',
                    selected: _selectedDoctorUserId == null,
                    onTap: () => setState(() => _selectedDoctorUserId = null),
                  ),
                  for (final d in doctors)
                    MsSelectChip(
                      label: d.fullName,
                      selected: _selectedDoctorUserId == d.userId,
                      onTap: () => setState(() {
                        _selectedDoctorUserId = d.userId;
                        if (d.specialtyId != null) {
                          _selectedSpecialtyId = d.specialtyId;
                        }
                      }),
                    ),
                ],
              ),
              if (_selectedDoctorUserId != null &&
                  !doctorMissing &&
                  newFee > 0) ...[
                const SizedBox(height: 8),
                Text(
                  'Phụ phí chỉ định áp dụng: ${ClinicDateUtils.formatVnd(newFee)}',
                  style: Theme.of(context)
                      .textTheme
                      .bodySmall
                      ?.copyWith(color: MsPalette.primary),
                ),
              ],
            ],
            const SizedBox(height: 18),
            MsButton(
              label: 'Xác nhận đổi lịch',
              icon: Icons.check_circle_outline,
              fullWidth: true,
              isLoading: _isSubmitting,
              onPressed: (_selectedShiftId == null ||
                      doctorLoading ||
                      doctorMissing)
                  ? null
                  : _submit,
            ),
          ],
        ),
      ),
    );
  }
}
