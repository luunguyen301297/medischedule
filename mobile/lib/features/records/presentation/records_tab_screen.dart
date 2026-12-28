import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';

import '../../../core/network/api_error.dart';
import '../../../core/theme/ms_palette.dart';
import '../../../core/utils/clinic_date_utils.dart';
import '../../../shared/widgets/ms_widgets.dart';
import '../../assistant/state/ai_care_providers.dart';

/// Tab 3: Tóm tắt Hồ sơ khám bệnh, Đơn thuốc đang dùng & Tư vấn AI theo hồ sơ.
class RecordsTabScreen extends ConsumerWidget {
  const RecordsTabScreen({super.key});

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final summaryAsync = ref.watch(patientCareSummaryProvider);
    final textTheme = Theme.of(context).textTheme;

    return Scaffold(
      appBar: AppBar(
        title: const Text('Hồ sơ khám'),
      ),
      body: SafeArea(
        child: RefreshIndicator(
          color: MsPalette.primary,
          backgroundColor: MsPalette.surface,
          onRefresh: () async {
            ref.invalidate(patientCareSummaryProvider);
            await ref.read(patientCareSummaryProvider.future);
          },
          child: summaryAsync.when(
            loading: () => ListView(
              padding: const EdgeInsets.all(16),
              children: const [
                MsSkeleton(height: 120),
                SizedBox(height: 12),
                MsSkeleton(height: 120),
              ],
            ),
            error: (err, _) => ListView(
              padding: const EdgeInsets.all(16),
              children: [
                MsStateView.error(
                  description: MsApiError.from(err).message,
                  onAction: () => ref.invalidate(patientCareSummaryProvider),
                ),
              ],
            ),
            data: (summary) {
              if (summary == null || !summary.hasMedicalHistory) {
                return ListView(
                  padding: const EdgeInsets.all(16),
                  children: [
                    MsStateView.empty(
                      icon: Icons.folder_shared_outlined,
                      title: 'Chưa có bệnh án đã ký',
                      description:
                          'Sau khi bác sĩ hoàn tất khám và ký bệnh án hoặc kê đơn thuốc, tóm tắt sức khỏe của bạn sẽ xuất hiện tại đây.',
                      actionLabel: 'Hỏi Trợ lý AI hoặc Đặt lịch',
                      onAction: () => context.push('/ai-chat'),
                    ),
                  ],
                );
              }

              return CustomScrollView(
                physics: const AlwaysScrollableScrollPhysics(),
                slivers: [
                  SliverPadding(
                    padding: const EdgeInsets.all(16),
                    sliver: SliverList.list(
                      children: [
                        if (summary.latestDiagnosis != null) ...[
                          MsFlatCard(
                            child: Column(
                              crossAxisAlignment: CrossAxisAlignment.start,
                              children: [
                                const MsStatusBadge(
                                  label: 'Chẩn đoán gần nhất',
                                  tone: MsStatusTone.info,
                                ),
                                const SizedBox(height: 10),
                                Text(
                                  summary.latestDiagnosis!,
                                  style: textTheme.titleMedium,
                                ),
                                if (summary.latestVisitDate != null) ...[
                                  const SizedBox(height: 4),
                                  Text(
                                    'Ngày khám: ${ClinicDateUtils.formatDmy(summary.latestVisitDate)}'
                                    '${summary.latestDoctorName != null ? " · ${summary.latestDoctorName}" : ""}',
                                    style: textTheme.bodyMedium,
                                  ),
                                ],
                                if (summary.followUpDate != null) ...[
                                  const SizedBox(height: 6),
                                  Text(
                                    'Hẹn tái khám: ${ClinicDateUtils.formatDmy(summary.followUpDate)}',
                                    style: textTheme.bodySmall?.copyWith(
                                      color: MsPalette.primary,
                                      fontWeight: FontWeight.w600,
                                    ),
                                  ),
                                ],
                              ],
                            ),
                          ),
                          const SizedBox(height: 14),
                        ],
                        if (summary.activeDrugNames.isNotEmpty) ...[
                          MsFlatCard(
                            backgroundColor: MsPalette.primarySoft,
                            child: Column(
                              crossAxisAlignment: CrossAxisAlignment.start,
                              children: [
                                const MsStatusBadge(
                                  label: 'Thuốc đang trong đợt điều trị',
                                  tone: MsStatusTone.success,
                                  icon: Icons.medication_outlined,
                                ),
                                const SizedBox(height: 10),
                                for (final drug in summary.activeDrugNames)
                                  Padding(
                                    padding: const EdgeInsets.only(bottom: 4),
                                    child: Text(
                                      '• $drug',
                                      style: textTheme.titleSmall,
                                    ),
                                  ),
                              ],
                            ),
                          ),
                          const SizedBox(height: 14),
                        ],
                        MsButton(
                          label: 'Hỏi Trợ lý AI về tiến triển điều trị',
                          icon: Icons.auto_awesome_outlined,
                          fullWidth: true,
                          onPressed: () => context.push('/ai-chat'),
                        ),
                      ],
                    ),
                  ),
                ],
              );
            },
          ),
        ),
      ),
    );
  }
}
