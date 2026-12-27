import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';

import '../../../core/network/api_error.dart';
import '../../../core/theme/ms_palette.dart';
import '../../../core/theme/ms_theme.dart';
import '../../../core/utils/clinic_date_utils.dart';
import '../../../shared/widgets/ms_widgets.dart';
import '../../assistant/models/specialty_model.dart';
import '../../assistant/state/specialties_provider.dart';
import '../../auth/state/auth_session_notifier.dart';
import '../data/booking_repository.dart';
import '../models/booking_models.dart';
import '../state/booking_providers.dart';

/// Danh mục Chuyên khoa & Đội ngũ Bác sĩ (`AC-04`, `AC-05`).
class DoctorsDirectoryScreen extends ConsumerStatefulWidget {
  const DoctorsDirectoryScreen({
    super.key,
    this.initialSpecialtyName,
  });

  final String? initialSpecialtyName;

  @override
  ConsumerState<DoctorsDirectoryScreen> createState() =>
      _DoctorsDirectoryScreenState();
}

class _DoctorsDirectoryScreenState
    extends ConsumerState<DoctorsDirectoryScreen> {
  final TextEditingController _searchController = TextEditingController();
  String? _selectedSpecialtyName;
  String _query = '';

  @override
  void initState() {
    super.initState();
    _selectedSpecialtyName = widget.initialSpecialtyName;
  }

  @override
  void dispose() {
    _searchController.dispose();
    super.dispose();
  }

  int? _resolveSpecialtyId(
    List<SpecialtyModel> specialties,
    String? specialtyName,
  ) {
    if (specialtyName == null || specialtyName.isEmpty) return null;
    for (final s in specialties) {
      if (s.name.toLowerCase() == specialtyName.toLowerCase()) {
        return s.id;
      }
    }
    return null;
  }

  void _openDoctorRequestSheet(PublicDoctorModel doctor) {
    showModalBottomSheet<void>(
      context: context,
      isScrollControlled: true,
      useSafeArea: true,
      backgroundColor: MsPalette.surface,
      shape: const RoundedRectangleBorder(
        borderRadius: BorderRadius.vertical(top: Radius.circular(16)),
        side: BorderSide(color: MsPalette.border),
      ),
      builder: (_) => _DoctorRequestSheet(doctor: doctor),
    );
  }

  @override
  Widget build(BuildContext context) {
    final specialtiesAsync = ref.watch(specialtiesProvider);
    final doctorsAsync = ref.watch(publicDoctorsProvider);
    final specialties =
        specialtiesAsync.asData?.value ?? const <SpecialtyModel>[];

    return Scaffold(
      appBar: AppBar(
        title: const Text('Chuyên khoa & Bác sĩ'),
      ),
      body: SafeArea(
        child: CustomScrollView(
          slivers: [
            SliverPadding(
              padding: const EdgeInsets.fromLTRB(16, 14, 16, 8),
              sliver: SliverToBoxAdapter(
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.stretch,
                  children: [
                    MsTextField(
                      hintText: 'Tìm theo tên bác sĩ hoặc chuyên khoa...',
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
                    if (specialties.isNotEmpty) ...[
                      const SizedBox(height: 12),
                      SingleChildScrollView(
                        scrollDirection: Axis.horizontal,
                        child: Row(
                          children: [
                            MsSelectChip(
                              label: 'Tất cả khoa',
                              selected: _selectedSpecialtyName == null,
                              onTap: () => setState(
                                () => _selectedSpecialtyName = null,
                              ),
                            ),
                            for (final sp in specialties) ...[
                              const SizedBox(width: 8),
                              MsSelectChip(
                                label: sp.name,
                                selected: _selectedSpecialtyName == sp.name,
                                onTap: () => setState(
                                  () => _selectedSpecialtyName = sp.name,
                                ),
                              ),
                            ],
                          ],
                        ),
                      ),
                    ],
                  ],
                ),
              ),
            ),
            doctorsAsync.when(
              loading: () => SliverPadding(
                padding: const EdgeInsets.all(16),
                sliver: SliverList.separated(
                  itemCount: 4,
                  separatorBuilder: (_, _) => const SizedBox(height: 12),
                  itemBuilder: (_, _) => const MsSkeleton(height: 132),
                ),
              ),
              error: (err, _) => SliverPadding(
                padding: const EdgeInsets.all(16),
                sliver: SliverToBoxAdapter(
                  child: MsStateView.error(
                    description: MsApiError.from(err).message,
                    onAction: () => ref.invalidate(publicDoctorsProvider),
                  ),
                ),
              ),
              data: (doctors) {
                final qLower = _query.toLowerCase();
                final filtered = doctors.where((d) {
                  final matchSpec = _selectedSpecialtyName == null ||
                      (d.specialtyName ?? '').toLowerCase() ==
                          _selectedSpecialtyName!.toLowerCase();
                  final matchQuery = qLower.isEmpty ||
                      d.displayTitle.toLowerCase().contains(qLower) ||
                      (d.specialtyName ?? '').toLowerCase().contains(qLower);
                  return matchSpec && matchQuery;
                }).toList(growable: false);

                if (filtered.isEmpty) {
                  return SliverPadding(
                    padding: const EdgeInsets.all(16),
                    sliver: SliverToBoxAdapter(
                      child: MsStateView.empty(
                        title: 'Không tìm thấy bác sĩ phù hợp',
                        description:
                            'Vui lòng thử chọn chuyên khoa khác hoặc đặt lịch theo buổi để phòng khám sắp xếp bác sĩ trực.',
                        actionLabel: 'Đặt lịch theo chuyên khoa',
                        onAction: () => context.push('/booking'),
                      ),
                    ),
                  );
                }

                return SliverPadding(
                  padding: const EdgeInsets.fromLTRB(16, 8, 16, 20),
                  sliver: SliverList.separated(
                    itemCount: filtered.length,
                    separatorBuilder: (_, _) => const SizedBox(height: 12),
                    itemBuilder: (context, index) {
                      final doc = filtered[index];
                      final specId =
                          _resolveSpecialtyId(specialties, doc.specialtyName);

                      return MsFlatCard(
                        child: Column(
                          crossAxisAlignment: CrossAxisAlignment.start,
                          children: [
                            Row(
                              crossAxisAlignment: CrossAxisAlignment.start,
                              children: [
                                Container(
                                  width: 48,
                                  height: 48,
                                  decoration: BoxDecoration(
                                    color: MsPalette.primaryTint,
                                    borderRadius: BorderRadius.circular(12),
                                    border:
                                        Border.all(color: MsPalette.border),
                                  ),
                                  child: const Icon(
                                    Icons.medical_services_outlined,
                                    color: MsPalette.primary,
                                  ),
                                ),
                                const SizedBox(width: 12),
                                Expanded(
                                  child: Column(
                                    crossAxisAlignment:
                                        CrossAxisAlignment.start,
                                    children: [
                                      Text(
                                        doc.displayTitle,
                                        style: Theme.of(context)
                                            .textTheme
                                            .titleMedium,
                                      ),
                                      const SizedBox(height: 4),
                                      Text(
                                        doc.specialtyName ??
                                            'Đa khoa / Chưa phân khoa',
                                        style: Theme.of(context)
                                            .textTheme
                                            .bodyMedium,
                                      ),
                                    ],
                                  ),
                                ),
                              ],
                            ),
                            const SizedBox(height: 10),
                            Wrap(
                              spacing: 8,
                              runSpacing: 6,
                              children: [
                                if (doc.acceptsDesignation)
                                  const MsStatusBadge(
                                    label: 'Nhận đặt chỉ định',
                                    tone: MsStatusTone.success,
                                  )
                                else
                                  const MsStatusBadge(
                                    label: 'Theo phân công ca trực',
                                    tone: MsStatusTone.info,
                                  ),
                                if (doc.licenseNo != null &&
                                    doc.licenseNo!.isNotEmpty)
                                  MsStatusBadge(
                                    label: 'CCHN: ${doc.licenseNo}',
                                    tone: MsStatusTone.info,
                                    icon: Icons.verified_outlined,
                                  ),
                              ],
                            ),
                            const SizedBox(height: 14),
                            Wrap(
                              spacing: 10,
                              runSpacing: 8,
                              children: [
                                MsButton(
                                  label: 'Đặt lịch khám',
                                  icon: Icons.calendar_today_outlined,
                                  onPressed: () {
                                    final params = <String, String>{
                                      'doctorUserId': '${doc.userId}',
                                      if (specId != null)
                                        'specialtyId': '$specId',
                                    };
                                    final uri = Uri(
                                      path: '/booking',
                                      queryParameters: params,
                                    );
                                    context.push(uri.toString());
                                  },
                                ),
                                if (doc.acceptsDesignation)
                                  MsButton(
                                    label: 'Yêu cầu đặt đích danh',
                                    variant: MsButtonVariant.secondary,
                                    icon: Icons.person_pin_outlined,
                                    onPressed: () =>
                                        _openDoctorRequestSheet(doc),
                                  ),
                              ],
                            ),
                          ],
                        ),
                      );
                    },
                  ),
                );
              },
            ),
          ],
        ),
      ),
    );
  }
}

/// Hộp gửi yêu cầu đặt đích danh bác sĩ chờ phòng khám xếp ca (`AC-05`).
class _DoctorRequestSheet extends ConsumerStatefulWidget {
  const _DoctorRequestSheet({required this.doctor});

  final PublicDoctorModel doctor;

  @override
  ConsumerState<_DoctorRequestSheet> createState() =>
      _DoctorRequestSheetState();
}

class _DoctorRequestSheetState extends ConsumerState<_DoctorRequestSheet> {
  final TextEditingController _nameController = TextEditingController();
  final TextEditingController _phoneController = TextEditingController();
  final TextEditingController _symptomsController = TextEditingController();

  late String _selectedDate;
  int? _selectedShiftId;
  bool _isSubmitting = false;
  String? _errorMessage;

  @override
  void initState() {
    super.initState();
    _selectedDate = ClinicDateUtils.todayIso();
  }

  @override
  void dispose() {
    _nameController.dispose();
    _phoneController.dispose();
    _symptomsController.dispose();
    super.dispose();
  }

  Future<void> _submit(bool isPatient, List<BookingShiftModel> shifts) async {
    final shiftId =
        _selectedShiftId ?? (shifts.isNotEmpty ? shifts.first.id : null);
    if (shiftId == null) {
      setState(() => _errorMessage = 'Vui lòng chọn buổi khám mong muốn.');
      return;
    }

    if (!isPatient) {
      if (_nameController.text.trim().isEmpty ||
          _phoneController.text.trim().length < 9) {
        setState(() {
          _errorMessage = 'Vui lòng nhập đầy đủ họ tên và số điện thoại.';
        });
        return;
      }
    }

    setState(() {
      _isSubmitting = true;
      _errorMessage = null;
    });

    try {
      final res = await ref.read(bookingRepositoryProvider).createDoctorRequest(
            isAuthenticatedPatient: isPatient,
            doctorUserId: widget.doctor.userId,
            date: _selectedDate,
            workShiftId: shiftId,
            fullName: _nameController.text,
            phone: _phoneController.text,
            symptoms: _symptomsController.text,
          );
      if (!mounted) return;
      Navigator.of(context).pop();
      ScaffoldMessenger.of(context)
        ..hideCurrentSnackBar()
        ..showSnackBar(
          SnackBar(
            content: Text(
              'Đã gửi yêu cầu đặt lịch với ${res.doctorName} (${ClinicDateUtils.formatDmy(res.date)} · ${res.workShiftName}).',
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
    final session = ref.watch(authSessionProvider);
    final shiftsAsync = ref.watch(bookingShiftsProvider);
    final shifts = shiftsAsync.asData?.value ?? const <BookingShiftModel>[];
    final activeShiftId =
        _selectedShiftId ?? (shifts.isNotEmpty ? shifts.first.id : null);
    final today = ClinicDateUtils.tryParseIsoDate(ClinicDateUtils.todayIso()) ??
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
                    'Yêu cầu đặt đích danh',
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
              '${widget.doctor.displayTitle} · ${widget.doctor.specialtyName ?? "Đa khoa"}',
              style: Theme.of(context).textTheme.bodyMedium,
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
              'Chọn ngày mong muốn',
              style: Theme.of(context).textTheme.titleSmall,
            ),
            const SizedBox(height: 8),
            SingleChildScrollView(
              scrollDirection: Axis.horizontal,
              child: Row(
                children: List<Widget>.generate(7, (i) {
                  final d = today.add(Duration(days: i));
                  final iso = ClinicDateUtils.toIsoDate(d);
                  return Padding(
                    padding: EdgeInsets.only(right: i == 6 ? 0 : 8),
                    child: MsSelectChip(
                      label:
                          '${ClinicDateUtils.shortWeekday(d)} ${d.day}/${d.month}',
                      selected: _selectedDate == iso,
                      onTap: () => setState(() => _selectedDate = iso),
                    ),
                  );
                }),
              ),
            ),
            const SizedBox(height: 14),
            Text(
              'Chọn buổi khám',
              style: Theme.of(context).textTheme.titleSmall,
            ),
            const SizedBox(height: 8),
            Wrap(
              spacing: 8,
              runSpacing: 8,
              children: shifts
                  .map(
                    (s) => MsSelectChip(
                      label: '${s.name} (${s.timeRangeLabel})',
                      selected: activeShiftId == s.id,
                      onTap: () => setState(() => _selectedShiftId = s.id),
                    ),
                  )
                  .toList(growable: false),
            ),
            if (!session.isAuthenticated) ...[
              const SizedBox(height: 14),
              MsTextField(
                label: 'Họ và tên *',
                controller: _nameController,
                hintText: 'Nhập họ tên người khám',
              ),
              const SizedBox(height: 12),
              MsTextField(
                label: 'Số điện thoại *',
                controller: _phoneController,
                keyboardType: TextInputType.phone,
                hintText: '0901234567',
              ),
            ],
            const SizedBox(height: 12),
            MsTextField(
              label: 'Triệu chứng / Ghi chú',
              controller: _symptomsController,
              maxLines: 2,
              hintText: 'Mô tả ngắn gọn lý do khám...',
            ),
            const SizedBox(height: 18),
            MsButton(
              label: 'Gửi yêu cầu xếp lịch',
              icon: Icons.send_outlined,
              fullWidth: true,
              isLoading: _isSubmitting,
              onPressed: () => _submit(session.isAuthenticated, shifts),
            ),
          ],
        ),
      ),
    );
  }
}
