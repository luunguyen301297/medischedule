import 'package:flutter/foundation.dart';
import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';

import '../../../core/theme/ms_palette.dart';
import '../../../shared/widgets/ms_widgets.dart';
import '../../appointments/state/appointments_providers.dart';
import '../../auth/presentation/medi_schedule_logo.dart';
import '../../auth/state/auth_session_notifier.dart';

/// Tab 4: Tài khoản Bệnh nhân, Hồ sơ cá nhân & Cài đặt nhắc giờ hẹn (`AC-01`, `AC-03`, `AC-16`).
class AccountTabScreen extends ConsumerWidget {
  const AccountTabScreen({
    super.key,
    this.showDebugTools = kDebugMode,
  });

  final bool showDebugTools;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final session = ref.watch(authSessionProvider);
    final reminderState = ref.watch(appointmentReminderProvider);
    final textTheme = Theme.of(context).textTheme;

    return Scaffold(
      appBar: AppBar(
        title: const Text('Tài khoản'),
      ),
      body: SafeArea(
        child: CustomScrollView(
          slivers: [
            SliverPadding(
              padding: const EdgeInsets.all(16),
              sliver: SliverList.list(
                children: [
                  if (session.isAuthenticated) ...[
                    MsFlatCard(
                      child: Column(
                        crossAxisAlignment: CrossAxisAlignment.start,
                        children: [
                          const MsStatusBadge(
                            label: 'Tài khoản Bệnh nhân',
                            tone: MsStatusTone.success,
                          ),
                          const SizedBox(height: 12),
                          Text(
                            session.user!.fullName,
                            style: textTheme.headlineSmall,
                          ),
                          const SizedBox(height: 4),
                          Text(
                            session.user!.email,
                            style: textTheme.bodyMedium,
                          ),
                          if (session.user!.phone != null &&
                              session.user!.phone!.isNotEmpty) ...[
                            const SizedBox(height: 2),
                            Text(
                              'SĐT: ${session.user!.phone}',
                              style: textTheme.bodyMedium,
                            ),
                          ],
                          const SizedBox(height: 14),
                          MsButton(
                            label: 'Hồ sơ bệnh nhân của tôi',
                            icon: Icons.assignment_ind_outlined,
                            fullWidth: true,
                            onPressed: () => context.push('/account/profile'),
                          ),
                          const SizedBox(height: 10),
                          MsButton(
                            label: 'Đăng xuất',
                            variant: MsButtonVariant.secondary,
                            icon: Icons.logout_outlined,
                            fullWidth: true,
                            onPressed: () async {
                              ref
                                  .read(appointmentReminderProvider.notifier)
                                  .clearAll();
                              await ref
                                  .read(authSessionProvider.notifier)
                                  .signOut();
                            },
                          ),
                        ],
                      ),
                    ),
                  ] else ...[
                    MsFlatCard(
                      backgroundColor: MsPalette.primarySoft,
                      child: Column(
                        crossAxisAlignment: CrossAxisAlignment.center,
                        children: [
                          const MediScheduleLogoMark(size: 56),
                          const SizedBox(height: 12),
                          Text(
                            'Chào mừng đến với MediSchedule',
                            textAlign: TextAlign.center,
                            style: textTheme.titleLarge,
                          ),
                          const SizedBox(height: 6),
                          Text(
                            'Đăng nhập hoặc tạo tài khoản Bệnh nhân để đặt lịch nhanh, theo dõi số thứ tự phòng khám và lưu hồ sơ sức khỏe.',
                            textAlign: TextAlign.center,
                            style: textTheme.bodyMedium,
                          ),
                          const SizedBox(height: 16),
                          MsButton(
                            label: 'Đăng nhập',
                            icon: Icons.login_outlined,
                            fullWidth: true,
                            onPressed: () => context.push('/login'),
                          ),
                          const SizedBox(height: 10),
                          MsButton(
                            label: 'Tạo tài khoản Bệnh nhân mới',
                            variant: MsButtonVariant.secondary,
                            icon: Icons.person_add_alt_1_outlined,
                            fullWidth: true,
                            onPressed: () => context.push('/register'),
                          ),
                        ],
                      ),
                    ),
                  ],
                  const SizedBox(height: 20),
                  const MsSectionHeader(
                    title: 'Thông báo & Nhắc lịch trên thiết bị',
                    subtitle: 'Đồng bộ tự động khi có lịch hẹn sắp tới',
                  ),
                  const SizedBox(height: 10),
                  MsFlatCard(
                    child: Row(
                      children: [
                        const Icon(
                          Icons.alarm_on_outlined,
                          color: MsPalette.primary,
                        ),
                        const SizedBox(width: 12),
                        Expanded(
                          child: Column(
                            crossAxisAlignment: CrossAxisAlignment.start,
                            children: [
                              Text(
                                'Nhắc trước giờ hẹn khám (24h & 2h)',
                                style: textTheme.titleSmall,
                              ),
                              Text(
                                reminderState.enabled
                                    ? 'Đang bật (${reminderState.entries.length} lịch hẹn đang theo dõi)'
                                    : 'Đang tắt lời nhắc trên thiết bị này',
                                style: textTheme.bodySmall,
                              ),
                            ],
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
                  if (showDebugTools) ...[
                    const SizedBox(height: 24),
                    const MsSectionHeader(
                      title: 'Công cụ kiểm định giao diện (Debug)',
                      subtitle:
                          'Chỉ hiển thị ở môi trường phát triển để nghiệm thu Design System',
                    ),
                    const SizedBox(height: 12),
                    MsFlatCard(
                      child: Column(
                        crossAxisAlignment: CrossAxisAlignment.start,
                        children: [
                          Text(
                            'Bộ 8 thành phần giao diện phẳng MsTheme',
                            style: textTheme.titleMedium,
                          ),
                          const SizedBox(height: 6),
                          Text(
                            'Kiểm tra đầy đủ các trạng thái Default, Selected, Disabled, Loading, Empty và Error.',
                            style: textTheme.bodyMedium,
                          ),
                          const SizedBox(height: 14),
                          MsButton(
                            label: 'Mở UI Kit Showcase',
                            variant: MsButtonVariant.secondary,
                            icon: Icons.palette_outlined,
                            fullWidth: true,
                            onPressed: () => context.push('/showcase'),
                          ),
                        ],
                      ),
                    ),
                  ],
                ],
              ),
            ),
          ],
        ),
      ),
    );
  }
}
