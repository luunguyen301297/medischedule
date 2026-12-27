import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../../core/network/api_error.dart';
import '../../../core/theme/ms_palette.dart';
import '../../../core/utils/clinic_date_utils.dart';
import '../../../shared/widgets/ms_widgets.dart';
import '../../auth/state/auth_session_notifier.dart';
import '../data/profile_repository.dart';
import '../models/patient_profile_model.dart';
import '../state/profile_providers.dart';

/// Màn hình xem & cập nhật Hồ sơ bệnh nhân cá nhân (`AC-03`).
/// Xử lý mượt cả khi tài khoản mới chưa có hồ sơ (`204 No Content`).
class ProfileScreen extends ConsumerStatefulWidget {
  const ProfileScreen({super.key});

  @override
  ConsumerState<ProfileScreen> createState() => _ProfileScreenState();
}

class _ProfileScreenState extends ConsumerState<ProfileScreen> {
  final TextEditingController _fullNameController = TextEditingController();
  final TextEditingController _phoneController = TextEditingController();
  final TextEditingController _dobController = TextEditingController();
  final TextEditingController _nationalIdController = TextEditingController();
  final TextEditingController _addressController = TextEditingController();
  final TextEditingController _bhytNumberController = TextEditingController();
  final TextEditingController _bhytValidToController = TextEditingController();
  final TextEditingController _allergyController = TextEditingController();

  String? _gender;
  bool _hydrated = false;
  bool _isSaving = false;
  String? _errorBanner;
  Map<String, String> _fieldErrors = const <String, String>{};

  @override
  void dispose() {
    _fullNameController.dispose();
    _phoneController.dispose();
    _dobController.dispose();
    _nationalIdController.dispose();
    _addressController.dispose();
    _bhytNumberController.dispose();
    _bhytValidToController.dispose();
    _allergyController.dispose();
    super.dispose();
  }

  void _hydrateOnce(PatientProfileModel? profile) {
    if (_hydrated) return;
    _hydrated = true;
    final user = ref.read(authSessionProvider).user;
    _fullNameController.text = profile?.fullName ?? user?.fullName ?? '';
    _phoneController.text = profile?.phone ?? user?.phone ?? '';
    _dobController.text = profile?.dateOfBirth ?? '';
    _gender = profile?.gender;
    _nationalIdController.text = profile?.nationalId ?? '';
    _addressController.text = profile?.address ?? '';
    _bhytNumberController.text = profile?.bhytNumber ?? '';
    _bhytValidToController.text = profile?.bhytValidTo ?? '';
    _allergyController.text = profile?.allergyNote ?? '';
  }

  Future<void> _pickDate({
    required TextEditingController controller,
    required DateTime firstDate,
    required DateTime lastDate,
    DateTime? fallbackInitial,
  }) async {
    final current = ClinicDateUtils.tryParseIsoDate(controller.text) ??
        fallbackInitial ??
        DateTime(1995, 1, 1);
    final picked = await showDatePicker(
      context: context,
      initialDate: current.isBefore(firstDate)
          ? firstDate
          : (current.isAfter(lastDate) ? lastDate : current),
      firstDate: firstDate,
      lastDate: lastDate,
    );
    if (picked != null && mounted) {
      setState(() {
        controller.text = ClinicDateUtils.toIsoDate(picked);
      });
    }
  }

  Future<void> _save() async {
    final fullName = _fullNameController.text.trim();
    final phone = _phoneController.text.trim();

    final localErrors = <String, String>{};
    if (fullName.isEmpty) {
      localErrors['fullName'] = 'Vui lòng nhập họ và tên.';
    }
    if (phone.length < 9) {
      localErrors['phone'] = 'Vui lòng nhập số điện thoại liên hệ hợp lệ.';
    }
    if (localErrors.isNotEmpty) {
      setState(() {
        _fieldErrors = localErrors;
        _errorBanner = null;
      });
      return;
    }

    setState(() {
      _isSaving = true;
      _errorBanner = null;
      _fieldErrors = const <String, String>{};
    });

    try {
      await ref.read(profileRepositoryProvider).updateMyProfile(
            PatientProfileUpdateBody(
              fullName: fullName,
              phone: phone,
              dateOfBirth: _dobController.text,
              gender: _gender,
              nationalId: _nationalIdController.text,
              address: _addressController.text,
              bhytNumber: _bhytNumberController.text,
              bhytValidTo: _bhytValidToController.text,
              allergyNote: _allergyController.text,
            ),
          );
      ref.invalidate(myProfileProvider);
      await ref.read(authSessionProvider.notifier).refreshMe();
      if (!mounted) return;
      ScaffoldMessenger.of(context)
        ..hideCurrentSnackBar()
        ..showSnackBar(
          const SnackBar(
            content: Text('Đã lưu hồ sơ bệnh nhân thành công.'),
          ),
        );
    } catch (err) {
      if (!mounted) return;
      final apiErr = MsApiError.from(err);
      setState(() {
        _errorBanner = apiErr.message;
        _fieldErrors = apiErr.fields;
      });
    } finally {
      if (mounted) {
        setState(() => _isSaving = false);
      }
    }
  }

  @override
  Widget build(BuildContext context) {
    final profileAsync = ref.watch(myProfileProvider);
    final textTheme = Theme.of(context).textTheme;

    return Scaffold(
      appBar: AppBar(
        title: const Text('Hồ sơ bệnh nhân của tôi'),
      ),
      body: SafeArea(
        child: profileAsync.when(
          loading: () => Padding(
            padding: const EdgeInsets.all(16),
            child: Column(
              children: const [
                MsSkeleton(height: 92),
                SizedBox(height: 12),
                MsSkeleton(height: 220),
              ],
            ),
          ),
          error: (err, _) => Padding(
            padding: const EdgeInsets.all(16),
            child: MsStateView.error(
              description: MsApiError.from(err).message,
              onAction: () => ref.invalidate(myProfileProvider),
            ),
          ),
          data: (profile) {
            _hydrateOnce(profile);

            return CustomScrollView(
              slivers: [
                SliverPadding(
                  padding: const EdgeInsets.all(16),
                  sliver: SliverList.list(
                    children: [
                      if (profile == null)
                        const MsFlatCard(
                          backgroundColor: MsPalette.primarySoft,
                          child: Row(
                            crossAxisAlignment: CrossAxisAlignment.start,
                            children: [
                              Icon(
                                Icons.info_outline,
                                color: MsPalette.primary,
                              ),
                              SizedBox(width: 10),
                              Expanded(
                                child: Text(
                                  'Tài khoản của bạn chưa có hồ sơ bệnh nhân tại phòng khám. '
                                  'Điền thông tin dưới đây để tạo sẵn hồ sơ trước khi đi khám.',
                                ),
                              ),
                            ],
                          ),
                        )
                      else
                        MsFlatCard(
                          backgroundColor: MsPalette.primarySoft,
                          child: Wrap(
                            spacing: 10,
                            runSpacing: 8,
                            crossAxisAlignment: WrapCrossAlignment.center,
                            children: [
                              MsStatusBadge(
                                label: 'Mã BN: ${profile.patientCode}',
                                tone: MsStatusTone.info,
                              ),
                              if (profile.bhytRate != null)
                                MsStatusBadge(
                                  label: 'BHYT ${profile.bhytRate}%',
                                  tone: MsStatusTone.success,
                                )
                              else if (profile.isBhytPendingVerification)
                                const MsStatusBadge(
                                  label: 'Thẻ BHYT chờ quầy xác nhận mức hưởng',
                                  tone: MsStatusTone.warning,
                                ),
                            ],
                          ),
                        ),
                      const SizedBox(height: 16),
                      if (_errorBanner != null && _errorBanner!.isNotEmpty) ...[
                        MsFlatCard(
                          borderColor: MsPalette.error,
                          padding: const EdgeInsets.all(12),
                          child: Text(
                            _errorBanner!,
                            style: textTheme.bodyMedium?.copyWith(
                              color: MsPalette.error,
                            ),
                          ),
                        ),
                        const SizedBox(height: 12),
                      ],
                      const MsSectionHeader(
                        title: 'Thông tin hành chính',
                        subtitle:
                            'Họ tên và số điện thoại sẽ đồng bộ với tài khoản của bạn',
                      ),
                      const SizedBox(height: 10),
                      MsFlatCard(
                        child: Column(
                          crossAxisAlignment: CrossAxisAlignment.stretch,
                          children: [
                            MsTextField(
                              label: 'Họ và tên *',
                              controller: _fullNameController,
                              prefixIcon: Icons.person_outline,
                              errorText: _fieldErrors['fullName'],
                            ),
                            const SizedBox(height: 14),
                            MsTextField(
                              label: 'Số điện thoại *',
                              controller: _phoneController,
                              keyboardType: TextInputType.phone,
                              prefixIcon: Icons.phone_outlined,
                              errorText: _fieldErrors['phone'],
                            ),
                            const SizedBox(height: 14),
                            MsTextField(
                              label: 'Ngày sinh (YYYY-MM-DD)',
                              hintText: '1995-08-20',
                              controller: _dobController,
                              prefixIcon: Icons.cake_outlined,
                              errorText: _fieldErrors['dateOfBirth'],
                              suffixIcon: IconButton(
                                tooltip: 'Chọn ngày sinh',
                                onPressed: () => _pickDate(
                                  controller: _dobController,
                                  firstDate: DateTime(1920),
                                  lastDate: ClinicDateUtils.nowInClinic(),
                                ),
                                icon: const Icon(
                                  Icons.calendar_month_outlined,
                                  color: MsPalette.primary,
                                ),
                              ),
                            ),
                            const SizedBox(height: 14),
                            Text('Giới tính', style: textTheme.titleSmall),
                            const SizedBox(height: 8),
                            Wrap(
                              spacing: 8,
                              runSpacing: 8,
                              children: [
                                MsSelectChip(
                                  label: 'Nam',
                                  selected: _gender == 'Nam',
                                  onTap: () =>
                                      setState(() => _gender = 'Nam'),
                                ),
                                MsSelectChip(
                                  label: 'Nữ',
                                  selected: _gender == 'Nữ',
                                  onTap: () =>
                                      setState(() => _gender = 'Nữ'),
                                ),
                                MsSelectChip(
                                  label: 'Khác',
                                  selected: _gender == 'Khác',
                                  onTap: () =>
                                      setState(() => _gender = 'Khác'),
                                ),
                              ],
                            ),
                            const SizedBox(height: 14),
                            MsTextField(
                              label: 'Số CCCD / CMND',
                              hintText: '079095001234',
                              controller: _nationalIdController,
                              keyboardType: TextInputType.number,
                              prefixIcon: Icons.credit_card_outlined,
                              errorText: _fieldErrors['nationalId'],
                            ),
                            const SizedBox(height: 14),
                            MsTextField(
                              label: 'Địa chỉ liên hệ',
                              hintText: 'Số nhà, đường, phường/xã, quận/huyện',
                              controller: _addressController,
                              prefixIcon: Icons.home_outlined,
                              maxLines: 2,
                              errorText: _fieldErrors['address'],
                            ),
                          ],
                        ),
                      ),
                      const SizedBox(height: 20),
                      const MsSectionHeader(
                        title: 'Bảo hiểm y tế & Lưu ý dị ứng',
                        subtitle:
                            'Mức hưởng BHYT sẽ được quầy lễ tân đối chiếu khi tiếp đón',
                      ),
                      const SizedBox(height: 10),
                      MsFlatCard(
                        child: Column(
                          crossAxisAlignment: CrossAxisAlignment.stretch,
                          children: [
                            MsTextField(
                              label: 'Mã số thẻ BHYT',
                              hintText: 'Ví dụ: DN4797912345678',
                              controller: _bhytNumberController,
                              prefixIcon: Icons.health_and_safety_outlined,
                              errorText: _fieldErrors['bhytNumber'],
                            ),
                            const SizedBox(height: 14),
                            MsTextField(
                              label: 'Hạn sử dụng thẻ BHYT (YYYY-MM-DD)',
                              hintText: '2027-12-31',
                              controller: _bhytValidToController,
                              prefixIcon: Icons.event_available_outlined,
                              errorText: _fieldErrors['bhytValidTo'],
                              suffixIcon: IconButton(
                                tooltip: 'Chọn hạn thẻ BHYT',
                                onPressed: () => _pickDate(
                                  controller: _bhytValidToController,
                                  firstDate: DateTime(2024),
                                  lastDate: DateTime(2036),
                                  fallbackInitial:
                                      ClinicDateUtils.nowInClinic(),
                                ),
                                icon: const Icon(
                                  Icons.calendar_month_outlined,
                                  color: MsPalette.primary,
                                ),
                              ),
                            ),
                            const SizedBox(height: 14),
                            MsTextField(
                              label: 'Ghi chú dị ứng thuốc / thực phẩm',
                              hintText:
                                  'Ví dụ: Dị ứng kháng sinh nhóm Penicillin, hải sản...',
                              controller: _allergyController,
                              maxLines: 3,
                              errorText: _fieldErrors['allergyNote'],
                            ),
                          ],
                        ),
                      ),
                      const SizedBox(height: 20),
                      MsButton(
                        label: 'Lưu hồ sơ',
                        icon: Icons.save_outlined,
                        fullWidth: true,
                        isLoading: _isSaving,
                        onPressed: _save,
                      ),
                    ],
                  ),
                ),
              ],
            );
          },
        ),
      ),
    );
  }
}
