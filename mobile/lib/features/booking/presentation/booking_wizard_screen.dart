import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';

import '../../../core/network/api_error.dart';
import '../../../core/theme/ms_palette.dart';
import '../../../core/theme/ms_theme.dart';
import '../../../core/utils/clinic_date_utils.dart';
import '../../../shared/widgets/ms_widgets.dart';
import '../../appointments/models/appointment_models.dart';
import '../../appointments/state/appointments_providers.dart';
import '../../assistant/models/specialty_model.dart';
import '../../assistant/state/specialties_provider.dart';
import '../../auth/state/auth_session_notifier.dart';
import '../data/booking_repository.dart';
import '../models/booking_models.dart';
import '../state/booking_providers.dart';

/// Wizard Đặt lịch khám 3 bước cho Khách, Bệnh nhân và Đặt hộ người thân
/// (`AC-06`..`AC-09`, `AC-14`, `AC-16`).
class BookingWizardScreen extends ConsumerStatefulWidget {
  const BookingWizardScreen({
    super.key,
    this.initialSpecialtyId,
    this.initialDoctorUserId,
    this.initialDate,
  });

  final int? initialSpecialtyId;
  final int? initialDoctorUserId;
  final String? initialDate;

  @override
  ConsumerState<BookingWizardScreen> createState() =>
      _BookingWizardScreenState();
}

class _BookingWizardScreenState extends ConsumerState<BookingWizardScreen> {
  static const List<String> _symptomHints = <String>[
    'Khám tổng quát định kỳ',
    'Sốt, đau họng, ho',
    'Đau nhức xương khớp',
    'Tái khám theo hẹn bác sĩ',
  ];

  final TextEditingController _fullNameController = TextEditingController();
  final TextEditingController _phoneController = TextEditingController();
  final TextEditingController _symptomsController = TextEditingController();

  int _step = 0;
  late String _selectedDate;
  int? _selectedShiftId;
  int? _selectedSpecialtyId;
  int? _selectedDoctorUserId;
  bool _forOther = false;
  bool _isSubmitting = false;
  String? _errorBanner;
  Map<String, String> _fieldErrors = const <String, String>{};
  BookingResultModel? _completedBooking;

  @override
  void initState() {
    super.initState();
    final today = ClinicDateUtils.todayIso();
    if (widget.initialDate != null &&
        widget.initialDate!.compareTo(today) >= 0) {
      _selectedDate = widget.initialDate!;
    } else {
      _selectedDate = today;
    }
    _selectedSpecialtyId = widget.initialSpecialtyId;
    _selectedDoctorUserId = widget.initialDoctorUserId;
  }

  @override
  void dispose() {
    _fullNameController.dispose();
    _phoneController.dispose();
    _symptomsController.dispose();
    super.dispose();
  }

  num _lookupDesignationFee(
    List<DesignationFeeModel> fees,
    int? specialtyId,
  ) {
    if (specialtyId == null) return 0;
    for (final f in fees) {
      if (f.specialtyId == specialtyId) return f.fee;
    }
    return 0;
  }

  Future<void> _pickCustomDate() async {
    final now =
        ClinicDateUtils.tryParseIsoDate(ClinicDateUtils.todayIso()) ??
            DateTime.now();
    final initial =
        ClinicDateUtils.tryParseIsoDate(_selectedDate) ?? now;
    final picked = await showDatePicker(
      context: context,
      initialDate: initial.isBefore(now) ? now : initial,
      firstDate: now,
      lastDate: now.add(const Duration(days: 90)),
    );
    if (picked != null && mounted) {
      setState(() {
        _selectedDate = ClinicDateUtils.toIsoDate(picked);
      });
    }
  }

  void _goNextFromStep1(List<BookingShiftModel> shifts) {
    final shiftId =
        _selectedShiftId ?? (shifts.isNotEmpty ? shifts.first.id : null);
    if (shiftId == null) {
      setState(() {
        _errorBanner = 'Hiện tại phòng khám chưa mở buổi khám trực tuyến.';
      });
      return;
    }
    setState(() {
      _selectedShiftId = shiftId;
      _errorBanner = null;
      _step = 1;
    });
  }

  void _goNextFromStep2(bool isAuthenticated) {
    final errors = <String, String>{};
    final name = _fullNameController.text.trim();
    final phone = _phoneController.text.trim();

    if (!isAuthenticated) {
      if (name.isEmpty) {
        errors['fullName'] = 'Vui lòng nhập họ và tên người khám.';
      }
      if (phone.length < 9) {
        errors['phone'] = 'Vui lòng nhập số điện thoại liên hệ hợp lệ.';
      }
    } else if (_forOther) {
      if (name.isEmpty) {
        errors['fullName'] = 'Vui lòng nhập họ và tên người thân đi khám.';
      }
      if (phone.isNotEmpty && phone.length < 9) {
        errors['phone'] = 'Số điện thoại không hợp lệ (hoặc để trống).';
      }
    }

    if (errors.isNotEmpty) {
      setState(() {
        _fieldErrors = errors;
        _errorBanner = null;
      });
      return;
    }

    setState(() {
      _fieldErrors = const <String, String>{};
      _errorBanner = null;
      _step = 2;
    });
  }

  Future<void> _submitBooking(
    bool isAuthenticated,
    List<BookingShiftModel> shifts,
  ) async {
    final shiftId =
        _selectedShiftId ?? (shifts.isNotEmpty ? shifts.first.id : null);
    if (shiftId == null) return;

    setState(() {
      _isSubmitting = true;
      _errorBanner = null;
      _fieldErrors = const <String, String>{};
    });

    try {
      final repo = ref.read(bookingRepositoryProvider);
      final BookingResultModel result;
      if (!isAuthenticated) {
        result = await repo.createGuestBooking(
          date: _selectedDate,
          workShiftId: shiftId,
          specialtyId: _selectedSpecialtyId,
          doctorUserId: _selectedDoctorUserId,
          symptoms: _symptomsController.text,
          fullName: _fullNameController.text,
          phone: _phoneController.text,
        );
      } else {
        result = await repo.createPatientBooking(
          date: _selectedDate,
          workShiftId: shiftId,
          specialtyId: _selectedSpecialtyId,
          doctorUserId: _selectedDoctorUserId,
          symptoms: _symptomsController.text,
          otherFullName: _forOther ? _fullNameController.text : null,
          otherPhone: _forOther ? _phoneController.text : null,
        );
      }

      final pass = QrPassData.fromBookingResult(result);
      ref.read(recentGuestPassProvider.notifier).savePass(pass);
      ref.read(appointmentReminderProvider.notifier).scheduleForPass(pass);
      if (isAuthenticated) {
        ref.invalidate(myAppointmentsProvider);
      }

      if (!mounted) return;
      setState(() {
        _completedBooking = result;
      });
    } catch (err) {
      if (!mounted) return;
      final apiErr = MsApiError.from(err);
      final normalizedFields = <String, String>{};
      for (final entry in apiErr.fields.entries) {
        final cleanKey = entry.key.replaceFirst(RegExp(r'^other\.'), '');
        normalizedFields[cleanKey] = entry.value;
      }
      setState(() {
        _errorBanner = apiErr.message;
        _fieldErrors = normalizedFields;
        if (normalizedFields.containsKey('fullName') ||
            normalizedFields.containsKey('phone')) {
          _step = 1;
        }
      });
    } finally {
      if (mounted) {
        setState(() => _isSubmitting = false);
      }
    }
  }

  @override
  Widget build(BuildContext context) {
    if (_completedBooking != null) {
      return _buildCompletedView(context, _completedBooking!);
    }

    final session = ref.watch(authSessionProvider);
    final shiftsAsync = ref.watch(bookingShiftsProvider);
    final specialtiesAsync = ref.watch(specialtiesProvider);
    final feesAsync = ref.watch(designationFeesProvider);

    final shifts = shiftsAsync.asData?.value ?? const <BookingShiftModel>[];
    final specialties =
        specialtiesAsync.asData?.value ?? const <SpecialtyModel>[];
    final fees = feesAsync.asData?.value ?? const <DesignationFeeModel>[];

    final effectiveShiftId =
        _selectedShiftId ?? (shifts.isNotEmpty ? shifts.first.id : null);

    final doctorsAsync = effectiveShiftId != null
        ? ref.watch(
            bookingDoctorsProvider(
              BookingDoctorsQuery(
                date: _selectedDate,
                shiftId: effectiveShiftId,
                specialtyId: _selectedSpecialtyId,
              ),
            ),
          )
        : const AsyncData<List<BookingDoctorModel>>(<BookingDoctorModel>[]);

    final doctors = doctorsAsync.asData?.value ?? const <BookingDoctorModel>[];

    // Luồng đặt mới: nếu đổi ngày/buổi/khoa khiến bác sĩ đang chọn không còn trực thì tự bỏ chọn
    if (_selectedDoctorUserId != null &&
        doctorsAsync.hasValue &&
        !doctors.any((d) => d.userId == _selectedDoctorUserId)) {
      WidgetsBinding.instance.addPostFrameCallback((_) {
        if (mounted &&
            _selectedDoctorUserId != null &&
            !doctors.any((d) => d.userId == _selectedDoctorUserId)) {
          setState(() => _selectedDoctorUserId = null);
        }
      });
    }

    BookingDoctorModel? selectedDoctor;
    for (final d in doctors) {
      if (d.userId == _selectedDoctorUserId) {
        selectedDoctor = d;
        break;
      }
    }
    final designationFee = selectedDoctor != null
        ? _lookupDesignationFee(
            fees,
            selectedDoctor.specialtyId ?? _selectedSpecialtyId,
          )
        : 0;

    return Scaffold(
      appBar: AppBar(
        leading: IconButton(
          tooltip: 'Quay lại',
          constraints: const BoxConstraints(
            minWidth: MsTheme.minTouchSize,
            minHeight: MsTheme.minTouchSize,
          ),
          onPressed: () {
            if (_step > 0) {
              setState(() => _step -= 1);
            } else if (context.canPop()) {
              context.pop();
            } else {
              context.go('/assistant');
            }
          },
          icon: const Icon(Icons.arrow_back_rounded),
        ),
        title: const Text('Đặt lịch khám'),
      ),
      body: SafeArea(
        child: Column(
          children: [
            _buildStepHeader(context),
            Expanded(
              child: CustomScrollView(
                slivers: [
                  SliverPadding(
                    padding: const EdgeInsets.all(16),
                    sliver: SliverList.list(
                      children: [
                        if (_errorBanner != null &&
                            _errorBanner!.isNotEmpty) ...[
                          MsFlatCard(
                            borderColor: MsPalette.error,
                            padding: const EdgeInsets.all(12),
                            child: Row(
                              crossAxisAlignment: CrossAxisAlignment.start,
                              children: [
                                const Icon(
                                  Icons.error_outline,
                                  color: MsPalette.error,
                                  size: 20,
                                ),
                                const SizedBox(width: 8),
                                Expanded(
                                  child: Text(
                                    _errorBanner!,
                                    style: Theme.of(context)
                                        .textTheme
                                        .bodyMedium
                                        ?.copyWith(color: MsPalette.error),
                                  ),
                                ),
                              ],
                            ),
                          ),
                          const SizedBox(height: 14),
                        ],
                        if (_step == 0)
                          _buildStep1(
                            context: context,
                            shiftsAsync: shiftsAsync,
                            shifts: shifts,
                            effectiveShiftId: effectiveShiftId,
                            specialties: specialties,
                            doctorsAsync: doctorsAsync,
                            doctors: doctors,
                            selectedDoctor: selectedDoctor,
                            designationFee: designationFee,
                          )
                        else if (_step == 1)
                          _buildStep2(context, session)
                        else
                          _buildStep3Summary(
                            context: context,
                            session: session,
                            shifts: shifts,
                            effectiveShiftId: effectiveShiftId,
                            specialties: specialties,
                            selectedDoctor: selectedDoctor,
                            designationFee: designationFee,
                          ),
                      ],
                    ),
                  ),
                ],
              ),
            ),
            _buildBottomActionBar(
              context: context,
              isAuthenticated: session.isAuthenticated,
              shifts: shifts,
            ),
          ],
        ),
      ),
    );
  }

  Widget _buildStepHeader(BuildContext context) {
    const titles = <String>[
      '1. Lịch & Bác sĩ',
      '2. Người khám',
      '3. Xác nhận',
    ];
    return Container(
      padding: const EdgeInsets.symmetric(horizontal: 16, vertical: 10),
      decoration: const BoxDecoration(
        color: MsPalette.surface,
        border: Border(bottom: BorderSide(color: MsPalette.border)),
      ),
      child: Row(
        children: List<Widget>.generate(titles.length, (i) {
          final active = i <= _step;
          return Expanded(
            child: Padding(
              padding: EdgeInsets.only(right: i < 2 ? 8 : 0),
              child: Column(
                crossAxisAlignment: CrossAxisAlignment.start,
                children: [
                  Container(
                    height: 4,
                    decoration: BoxDecoration(
                      color: active ? MsPalette.primary : MsPalette.primaryTint,
                      borderRadius: BorderRadius.circular(2),
                    ),
                  ),
                  const SizedBox(height: 6),
                  Text(
                    titles[i],
                    maxLines: 1,
                    overflow: TextOverflow.ellipsis,
                    style: Theme.of(context).textTheme.labelMedium?.copyWith(
                          color:
                              i == _step ? MsPalette.primary : MsPalette.inkSoft,
                          fontWeight:
                              i == _step ? FontWeight.w700 : FontWeight.w500,
                        ),
                  ),
                ],
              ),
            ),
          );
        }),
      ),
    );
  }

  Widget _buildStep1({
    required BuildContext context,
    required AsyncValue<List<BookingShiftModel>> shiftsAsync,
    required List<BookingShiftModel> shifts,
    required int? effectiveShiftId,
    required List<SpecialtyModel> specialties,
    required AsyncValue<List<BookingDoctorModel>> doctorsAsync,
    required List<BookingDoctorModel> doctors,
    required BookingDoctorModel? selectedDoctor,
    required num designationFee,
  }) {
    final today =
        ClinicDateUtils.tryParseIsoDate(ClinicDateUtils.todayIso()) ??
            DateTime.now();

    return Column(
      crossAxisAlignment: CrossAxisAlignment.start,
      children: [
        MsSectionHeader(
          title: 'Chọn ngày khám',
          subtitle: ClinicDateUtils.formatFullDate(_selectedDate),
          trailing: TextButton.icon(
            onPressed: _pickCustomDate,
            icon: const Icon(Icons.calendar_month_outlined, size: 18),
            label: const Text('Lịch tháng'),
          ),
        ),
        const SizedBox(height: 10),
        SingleChildScrollView(
          scrollDirection: Axis.horizontal,
          child: Row(
            children: List<Widget>.generate(14, (index) {
              final date = today.add(Duration(days: index));
              final iso = ClinicDateUtils.toIsoDate(date);
              final selected = _selectedDate == iso;
              final label = index == 0
                  ? 'Hôm nay (${date.day}/${date.month})'
                  : '${ClinicDateUtils.shortWeekday(date)} ${date.day}/${date.month}';
              return Padding(
                padding: EdgeInsets.only(right: index == 13 ? 0 : 8),
                child: MsSelectChip(
                  label: label,
                  selected: selected,
                  onTap: () => setState(() => _selectedDate = iso),
                ),
              );
            }),
          ),
        ),
        const SizedBox(height: 20),
        const MsSectionHeader(
          title: 'Chọn buổi khám',
          subtitle: 'Khung giờ hoạt động của phòng khám',
        ),
        const SizedBox(height: 10),
        shiftsAsync.when(
          loading: () => const MsSkeleton(height: 54),
          error: (err, _) => MsStateView.error(
            description: MsApiError.from(err).message,
            onAction: () => ref.invalidate(bookingShiftsProvider),
          ),
          data: (list) {
            if (list.isEmpty) {
              return MsStateView.empty(
                title: 'Chưa mở buổi khám',
                description:
                    'Phòng khám hiện chưa mở buổi khám trực tuyến nào.',
              );
            }
            return Wrap(
              spacing: 8,
              runSpacing: 8,
              children: list.map((shift) {
                return MsSelectChip(
                  label: '${shift.name} (${shift.timeRangeLabel})',
                  selected: effectiveShiftId == shift.id,
                  onTap: () => setState(() => _selectedShiftId = shift.id),
                );
              }).toList(growable: false),
            );
          },
        ),
        const SizedBox(height: 20),
        const MsSectionHeader(
          title: 'Chuyên khoa (Không bắt buộc)',
          subtitle:
              'Chưa biết khám khoa nào, bạn có thể để phòng khám sắp xếp',
        ),
        const SizedBox(height: 10),
        Wrap(
          spacing: 8,
          runSpacing: 8,
          children: [
            MsSelectChip(
              label: 'Chưa chọn khoa',
              selected: _selectedSpecialtyId == null,
              onTap: () => setState(() => _selectedSpecialtyId = null),
            ),
            for (final sp in specialties)
              MsSelectChip(
                label: sp.name,
                selected: _selectedSpecialtyId == sp.id,
                onTap: () => setState(() => _selectedSpecialtyId = sp.id),
              ),
          ],
        ),
        const SizedBox(height: 20),
        const MsSectionHeader(
          title: 'Bác sĩ trực buổi đã chọn',
          subtitle:
              'Chọn đích danh bác sĩ để hệ thống giữ khung giờ trống sớm nhất',
        ),
        const SizedBox(height: 10),
        doctorsAsync.when(
          loading: () => const MsSkeleton(height: 88),
          error: (err, _) => MsFlatCard(
            borderColor: MsPalette.border,
            child: Text(
              'Không tải được danh sách bác sĩ trực (${MsApiError.from(err).message}). '
              'Bạn vẫn có thể tiếp tục đặt lịch để phòng khám xếp bác sĩ khi check-in.',
            ),
          ),
          data: (docList) {
            return Column(
              crossAxisAlignment: CrossAxisAlignment.stretch,
              children: [
                MsFlatCard(
                  backgroundColor: _selectedDoctorUserId == null
                      ? MsPalette.primarySoft
                      : MsPalette.surface,
                  borderColor: _selectedDoctorUserId == null
                      ? MsPalette.primary
                      : MsPalette.border,
                  onTap: () => setState(() => _selectedDoctorUserId = null),
                  child: Row(
                    children: [
                      Icon(
                        _selectedDoctorUserId == null
                            ? Icons.radio_button_checked
                            : Icons.radio_button_off,
                        color: _selectedDoctorUserId == null
                            ? MsPalette.primary
                            : MsPalette.inkSoft,
                      ),
                      const SizedBox(width: 10),
                      Expanded(
                        child: Column(
                          crossAxisAlignment: CrossAxisAlignment.start,
                          children: [
                            Text(
                              'Phòng khám sắp xếp bác sĩ',
                              style: Theme.of(context).textTheme.titleSmall,
                            ),
                            Text(
                              'Không phát sinh phụ phí chỉ định bác sĩ',
                              style: Theme.of(context).textTheme.bodySmall,
                            ),
                          ],
                        ),
                      ),
                    ],
                  ),
                ),
                for (final doc in docList) ...[
                  const SizedBox(height: 8),
                  MsFlatCard(
                    backgroundColor: _selectedDoctorUserId == doc.userId
                        ? MsPalette.primarySoft
                        : MsPalette.surface,
                    borderColor: _selectedDoctorUserId == doc.userId
                        ? MsPalette.primary
                        : MsPalette.border,
                    onTap: () {
                      setState(() {
                        _selectedDoctorUserId = doc.userId;
                        if (doc.specialtyId != null) {
                          _selectedSpecialtyId = doc.specialtyId;
                        }
                      });
                    },
                    child: Row(
                      children: [
                        Icon(
                          _selectedDoctorUserId == doc.userId
                              ? Icons.radio_button_checked
                              : Icons.radio_button_off,
                          color: _selectedDoctorUserId == doc.userId
                              ? MsPalette.primary
                              : MsPalette.inkSoft,
                        ),
                        const SizedBox(width: 10),
                        Expanded(
                          child: Column(
                            crossAxisAlignment: CrossAxisAlignment.start,
                            children: [
                              Text(
                                doc.fullName,
                                style: Theme.of(context).textTheme.titleSmall,
                              ),
                              if (doc.specialtyName != null)
                                Text(
                                  doc.specialtyName!,
                                  style: Theme.of(context).textTheme.bodySmall,
                                ),
                            ],
                          ),
                        ),
                      ],
                    ),
                  ),
                ],
                if (selectedDoctor != null && designationFee > 0) ...[
                  const SizedBox(height: 10),
                  MsFlatCard(
                    backgroundColor: MsPalette.primarySoft,
                    padding: const EdgeInsets.all(12),
                    child: Row(
                      children: [
                        const Icon(
                          Icons.payments_outlined,
                          color: MsPalette.primary,
                          size: 20,
                        ),
                        const SizedBox(width: 10),
                        Expanded(
                          child: Text(
                            'Phụ phí chỉ định bác sĩ chuyên khoa: ${ClinicDateUtils.formatVnd(designationFee)}',
                            style: Theme.of(context)
                                .textTheme
                                .titleSmall
                                ?.copyWith(color: MsPalette.primary),
                          ),
                        ),
                      ],
                    ),
                  ),
                ],
              ],
            );
          },
        ),
      ],
    );
  }

  Widget _buildStep2(BuildContext context, AuthSessionState session) {
    final textTheme = Theme.of(context).textTheme;

    return Column(
      crossAxisAlignment: CrossAxisAlignment.start,
      children: [
        if (session.isAuthenticated) ...[
          const MsSectionHeader(
            title: 'Chọn người đi khám',
            subtitle: 'Đặt cho chính bạn hoặc đặt lịch hộ người thân',
          ),
          const SizedBox(height: 10),
          Wrap(
            spacing: 10,
            runSpacing: 8,
            children: [
              MsSelectChip(
                label: 'Cho bản thân',
                icon: Icons.person_outline,
                selected: !_forOther,
                onTap: () => setState(() => _forOther = false),
              ),
              MsSelectChip(
                label: 'Đặt hộ người thân',
                icon: Icons.family_restroom_outlined,
                selected: _forOther,
                onTap: () => setState(() => _forOther = true),
              ),
            ],
          ),
          const SizedBox(height: 14),
          if (!_forOther)
            MsFlatCard(
              backgroundColor: MsPalette.primarySoft,
              child: Column(
                crossAxisAlignment: CrossAxisAlignment.start,
                children: [
                  Text(
                    session.user!.fullName,
                    style: textTheme.titleMedium,
                  ),
                  const SizedBox(height: 4),
                  Text(
                    'SĐT liên hệ: ${session.user!.phone ?? session.user!.email}',
                    style: textTheme.bodyMedium,
                  ),
                ],
              ),
            )
          else
            MsFlatCard(
              child: Column(
                crossAxisAlignment: CrossAxisAlignment.stretch,
                children: [
                  MsTextField(
                    label: 'Họ và tên người thân *',
                    hintText: 'Ví dụ: Trần Thị Bình',
                    controller: _fullNameController,
                    prefixIcon: Icons.person_outline,
                    errorText: _fieldErrors['fullName'],
                  ),
                  const SizedBox(height: 14),
                  MsTextField(
                    label: 'Số điện thoại người thân (Tùy chọn)',
                    hintText:
                        'Để trống sẽ dùng SĐT tài khoản (${session.user!.phone ?? "của bạn"})',
                    controller: _phoneController,
                    keyboardType: TextInputType.phone,
                    prefixIcon: Icons.phone_outlined,
                    errorText: _fieldErrors['phone'],
                  ),
                ],
              ),
            ),
        ] else ...[
          const MsSectionHeader(
            title: 'Thông tin người khám',
            subtitle:
                'Chưa cần tài khoản — phòng khám sẽ liên hệ và gửi mã lịch qua số điện thoại này',
          ),
          const SizedBox(height: 10),
          MsFlatCard(
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.stretch,
              children: [
                MsTextField(
                  label: 'Họ và tên người khám *',
                  hintText: 'Ví dụ: Nguyễn Văn An',
                  controller: _fullNameController,
                  prefixIcon: Icons.person_outline,
                  errorText: _fieldErrors['fullName'],
                ),
                const SizedBox(height: 14),
                MsTextField(
                  label: 'Số điện thoại liên hệ *',
                  hintText: '0901234567',
                  controller: _phoneController,
                  keyboardType: TextInputType.phone,
                  prefixIcon: Icons.phone_outlined,
                  errorText: _fieldErrors['phone'],
                ),
              ],
            ),
          ),
        ],
        const SizedBox(height: 20),
        const MsSectionHeader(
          title: 'Triệu chứng / Lý do khám',
          subtitle: 'Giúp bác sĩ chuẩn bị trước khi tiếp đón (tối đa 500 ký tự)',
        ),
        const SizedBox(height: 10),
        MsFlatCard(
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              MsTextField(
                hintText: 'Mô tả triệu chứng, thời gian khởi phát...',
                controller: _symptomsController,
                maxLines: 3,
                errorText: _fieldErrors['symptoms'],
              ),
              const SizedBox(height: 10),
              Wrap(
                spacing: 8,
                runSpacing: 8,
                children: _symptomHints.map((hint) {
                  return ActionChip(
                    label: Text(hint),
                    backgroundColor: MsPalette.primaryTint,
                    side: const BorderSide(color: MsPalette.border),
                    onPressed: () {
                      setState(() {
                        _symptomsController.text = hint;
                      });
                    },
                  );
                }).toList(growable: false),
              ),
            ],
          ),
        ),
      ],
    );
  }

  Widget _buildStep3Summary({
    required BuildContext context,
    required AuthSessionState session,
    required List<BookingShiftModel> shifts,
    required int? effectiveShiftId,
    required List<SpecialtyModel> specialties,
    required BookingDoctorModel? selectedDoctor,
    required num designationFee,
  }) {
    BookingShiftModel? shift;
    for (final s in shifts) {
      if (s.id == effectiveShiftId) {
        shift = s;
        break;
      }
    }
    SpecialtyModel? specialty;
    for (final sp in specialties) {
      if (sp.id == _selectedSpecialtyId) {
        specialty = sp;
        break;
      }
    }

    final patientName = (session.isAuthenticated && !_forOther)
        ? session.user!.fullName
        : _fullNameController.text.trim();
    final contactPhone = (session.isAuthenticated && !_forOther)
        ? (session.user!.phone ?? session.user!.email)
        : (_phoneController.text.trim().isNotEmpty
            ? _phoneController.text.trim()
            : (session.user?.phone ?? 'Dùng SĐT tài khoản'));

    return Column(
      crossAxisAlignment: CrossAxisAlignment.start,
      children: [
        const MsSectionHeader(
          title: 'Kiểm tra thông tin phiếu hẹn',
          subtitle: 'Vui lòng rà soát trước khi bấm Xác nhận đặt lịch',
        ),
        const SizedBox(height: 12),
        MsFlatCard(
          child: Column(
            children: [
              _SummaryRow(
                label: 'Người khám',
                value: session.isAuthenticated && _forOther
                    ? '$patientName (Đặt hộ)'
                    : patientName,
              ),
              _SummaryRow(label: 'Số điện thoại', value: contactPhone),
              _SummaryRow(
                label: 'Ngày khám',
                value: ClinicDateUtils.formatFullDate(_selectedDate),
              ),
              _SummaryRow(
                label: 'Buổi khám',
                value: shift != null
                    ? '${shift.name} (${shift.timeRangeLabel})'
                    : 'Chưa chọn',
              ),
              _SummaryRow(
                label: 'Chuyên khoa',
                value: specialty?.name ??
                    selectedDoctor?.specialtyName ??
                    'Chưa chọn (phòng khám tư vấn)',
              ),
              _SummaryRow(
                label: 'Bác sĩ',
                value: selectedDoctor?.fullName ?? 'Phòng khám sắp xếp',
              ),
              if (selectedDoctor != null && designationFee > 0)
                _SummaryRow(
                  label: 'Phụ phí chỉ định',
                  value: ClinicDateUtils.formatVnd(designationFee),
                  highlight: true,
                ),
              _SummaryRow(
                label: 'Triệu chứng',
                value: _symptomsController.text.trim().isEmpty
                    ? 'Không ghi chú'
                    : _symptomsController.text.trim(),
              ),
            ],
          ),
        ),
      ],
    );
  }

  Widget _buildBottomActionBar({
    required BuildContext context,
    required bool isAuthenticated,
    required List<BookingShiftModel> shifts,
  }) {
    return Container(
      padding: const EdgeInsets.fromLTRB(16, 12, 16, 14),
      decoration: const BoxDecoration(
        color: MsPalette.surface,
        border: Border(top: BorderSide(color: MsPalette.border)),
      ),
      child: Row(
        children: [
          if (_step > 0) ...[
            MsButton(
              label: 'Quay lại',
              variant: MsButtonVariant.secondary,
              onPressed:
                  _isSubmitting ? null : () => setState(() => _step -= 1),
            ),
            const SizedBox(width: 10),
          ],
          Expanded(
            child: MsButton(
              label: _step < 2 ? 'Tiếp tục' : 'Xác nhận đặt lịch',
              icon: _step < 2
                  ? Icons.arrow_forward_rounded
                  : Icons.check_circle_outline,
              isLoading: _isSubmitting,
              fullWidth: true,
              onPressed: () {
                if (_step == 0) {
                  _goNextFromStep1(shifts);
                } else if (_step == 1) {
                  _goNextFromStep2(isAuthenticated);
                } else {
                  _submitBooking(isAuthenticated, shifts);
                }
              },
            ),
          ),
        ],
      ),
    );
  }

  Widget _buildCompletedView(BuildContext context, BookingResultModel result) {
    final textTheme = Theme.of(context).textTheme;
    final reminderState = ref.watch(appointmentReminderProvider);
    final timeHhMm = result.expectedTimeHhMm;

    return Scaffold(
      appBar: AppBar(
        automaticallyImplyLeading: false,
        title: const Text('Phiếu hẹn đặt thành công'),
      ),
      body: SafeArea(
        child: CustomScrollView(
          slivers: [
            SliverPadding(
              padding: const EdgeInsets.all(16),
              sliver: SliverList.list(
                children: [
                  MsFlatCard(
                    backgroundColor: MsPalette.primarySoft,
                    child: Column(
                      children: [
                        const MsStatusBadge(
                          label: 'Đã giữ lịch khám thành công',
                          tone: MsStatusTone.success,
                        ),
                        const SizedBox(height: 14),
                        MsQrCodeView(
                          data: result.bookingCode,
                          size: 190,
                        ),
                        const SizedBox(height: 12),
                        SelectableText(
                          result.bookingCode,
                          textAlign: TextAlign.center,
                          style: textTheme.headlineSmall?.copyWith(
                            color: MsPalette.primary,
                            fontWeight: FontWeight.w700,
                          ),
                        ),
                        const SizedBox(height: 8),
                        MsButton(
                          label: 'Sao chép mã lịch',
                          variant: MsButtonVariant.secondary,
                          icon: Icons.copy_rounded,
                          onPressed: () async {
                            await Clipboard.setData(
                              ClipboardData(text: result.bookingCode),
                            );
                            if (!context.mounted) return;
                            ScaffoldMessenger.of(context)
                              ..hideCurrentSnackBar()
                              ..showSnackBar(
                                SnackBar(
                                  content: Text(
                                    'Đã sao chép mã lịch ${result.bookingCode}',
                                  ),
                                ),
                              );
                          },
                        ),
                      ],
                    ),
                  ),
                  const SizedBox(height: 14),
                  MsFlatCard(
                    child: Column(
                      children: [
                        _SummaryRow(
                          label: 'Người khám',
                          value: result.patientName,
                        ),
                        _SummaryRow(
                          label: 'Ngày khám',
                          value: ClinicDateUtils.formatFullDate(
                            result.visitDate,
                          ),
                        ),
                        _SummaryRow(
                          label: 'Buổi / Giờ khám',
                          value: timeHhMm != null
                              ? 'Buổi ${result.workShiftName ?? ""} · Dự kiến $timeHhMm'
                              : 'Buổi ${result.workShiftName ?? ""} · Xếp giờ khi check-in',
                          highlight: true,
                        ),
                        _SummaryRow(
                          label: 'Bác sĩ',
                          value: result.doctorName ??
                              'Phòng khám sắp xếp khi tiếp đón',
                        ),
                      ],
                    ),
                  ),
                  const SizedBox(height: 12),
                  MsFlatCard(
                    child: Row(
                      children: [
                        const Icon(
                          Icons.alarm_on_outlined,
                          color: MsPalette.primary,
                        ),
                        const SizedBox(width: 10),
                        Expanded(
                          child: Text(
                            reminderState.enabled
                                ? 'Đã bật nhắc lịch trước 24 giờ và 2 giờ khám trên thiết bị'
                                : 'Nhắc lịch hẹn trên thiết bị đang tắt',
                            style: textTheme.bodyMedium,
                          ),
                        ),
                        Switch.adaptive(
                          value: reminderState.enabled,
                          activeTrackColor: MsPalette.primary,
                          onChanged: (val) => ref
                              .read(appointmentReminderProvider.notifier)
                              .setEnabled(val),
                        ),
                      ],
                    ),
                  ),
                  const SizedBox(height: 18),
                  MsButton(
                    label: 'Xem mục Lịch hẹn',
                    icon: Icons.event_note_outlined,
                    fullWidth: true,
                    onPressed: () => context.go('/appointments'),
                  ),
                  const SizedBox(height: 10),
                  MsButton(
                    label: 'Về Trợ lý y tế',
                    variant: MsButtonVariant.secondary,
                    fullWidth: true,
                    onPressed: () => context.go('/assistant'),
                  ),
                ],
              ),
            ),
          ],
        ),
      ),
    );
  }
}

class _SummaryRow extends StatelessWidget {
  const _SummaryRow({
    required this.label,
    required this.value,
    this.highlight = false,
  });

  final String label;
  final String value;
  final bool highlight;

  @override
  Widget build(BuildContext context) {
    final textTheme = Theme.of(context).textTheme;
    return Padding(
      padding: const EdgeInsets.symmetric(vertical: 6),
      child: Row(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          SizedBox(
            width: 114,
            child: Text(label, style: textTheme.bodyMedium),
          ),
          const SizedBox(width: 8),
          Expanded(
            child: Text(
              value,
              style: textTheme.titleSmall?.copyWith(
                color: highlight ? MsPalette.primary : MsPalette.ink,
                fontWeight: highlight ? FontWeight.w700 : FontWeight.w600,
              ),
            ),
          ),
        ],
      ),
    );
  }
}
