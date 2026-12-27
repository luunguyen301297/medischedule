import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';

import '../../../shared/widgets/ms_widgets.dart';
import '../../auth/state/auth_session_notifier.dart';

/// Tab 3: Hồ sơ khám bệnh, Kết quả cận lâm sàng & Nhắc uống thuốc.
class RecordsTabScreen extends ConsumerWidget {
  const RecordsTabScreen({super.key});

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final session = ref.watch(authSessionProvider);

    return Scaffold(
      appBar: AppBar(
        title: const Text('Hồ sơ khám'),
      ),
      body: SafeArea(
        child: CustomScrollView(
          slivers: [
            SliverPadding(
              padding: const EdgeInsets.all(16),
              sliver: SliverList.list(
                children: [
                  if (!session.isAuthenticated)
                    MsStateView.empty(
                      icon: Icons.assignment_outlined,
                      title: 'Bảo mật hồ sơ sức khỏe cá nhân',
                      description:
                          'Đăng nhập tài khoản Bệnh nhân để xem lịch sử khám bệnh, kết quả xét nghiệm, đơn thuốc điện tử và lịch nhắc uống thuốc.',
                      actionLabel: 'Đăng nhập Bệnh nhân',
                      onAction: () => context.push('/login'),
                    )
                  else
                    MsFlatCard(
                      child: Column(
                        crossAxisAlignment: CrossAxisAlignment.start,
                        children: [
                          const MsStatusBadge(
                            label: 'Hồ sơ được bảo vệ',
                            tone: MsStatusTone.info,
                            icon: Icons.verified_user_outlined,
                          ),
                          const SizedBox(height: 12),
                          Text(
                            'Hồ sơ khám của ${session.user!.fullName}',
                            style: Theme.of(context).textTheme.titleMedium,
                          ),
                          const SizedBox(height: 6),
                          Text(
                            'Bệnh án điện tử, file kết quả cận lâm sàng và nhắc uống thuốc sẽ được triển khai chi tiết ở Lô 3.',
                            style: Theme.of(context).textTheme.bodyMedium,
                          ),
                        ],
                      ),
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
