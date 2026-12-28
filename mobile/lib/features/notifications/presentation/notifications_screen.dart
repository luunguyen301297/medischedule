import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';

import '../../../core/network/api_error.dart';
import '../../../core/theme/ms_palette.dart';
import '../../../core/theme/ms_theme.dart';
import '../../../core/utils/clinic_date_utils.dart';
import '../../../shared/widgets/ms_widgets.dart';
import '../../appointments/models/appointment_models.dart';
import '../../appointments/presentation/qr_pass_sheet.dart';
import '../../appointments/state/appointments_providers.dart';
import '../models/notification_models.dart';
import '../state/notifications_providers.dart';

/// Màn hình Trung tâm Thông báo Bệnh nhân (`AC-15`).
/// Chạm vào thông báo sẽ tự động đánh dấu đã đọc và mở chi tiết lịch khám tương ứng.
class NotificationsScreen extends ConsumerWidget {
  const NotificationsScreen({super.key});

  String _formatTimestamp(String rawIso) {
    if (rawIso.isEmpty) return '';
    final datePart = rawIso.length >= 10 ? rawIso.substring(0, 10) : rawIso;
    final hhmm = ClinicDateUtils.extractHhMm(rawIso);
    if (hhmm != null) {
      return '$hhmm · ${ClinicDateUtils.formatDmy(datePart)}';
    }
    return ClinicDateUtils.formatDmy(datePart);
  }

  IconData _iconForType(String type) {
    final upper = type.toUpperCase();
    if (upper.contains('MEDICATION') || upper.contains('RX')) {
      return Icons.medication_outlined;
    }
    if (upper.contains('CANCEL') || upper.contains('ALERT')) {
      return Icons.warning_amber_rounded;
    }
    return Icons.event_note_outlined;
  }

  bool _isAppointmentRelated(NotificationItemModel item) {
    final upper = item.type.toUpperCase();
    if (upper.contains('APPOINTMENT') ||
        upper.contains('CHECKED_IN') ||
        upper.contains('QUEUE') ||
        upper.contains('DOCTOR_REQUEST')) {
      return true;
    }
    final p = item.payload;
    if (p != null &&
        (p.containsKey('appointmentId') || p.containsKey('bookingCode'))) {
      return true;
    }
    return false;
  }

  MyAppointmentModel? _matchAppointment(
    NotificationItemModel item,
    List<MyAppointmentModel> appointments,
  ) {
    if (appointments.isEmpty) return null;

    final payload = item.payload;
    if (payload != null) {
      final rawId = payload['appointmentId'];
      final targetId = rawId is num
          ? rawId.toInt()
          : int.tryParse(rawId?.toString() ?? '');
      if (targetId != null) {
        for (final a in appointments) {
          if (a.id == targetId) return a;
        }
      }

      final rawCode = payload['bookingCode']?.toString().trim();
      if (rawCode != null && rawCode.isNotEmpty) {
        final codeUpper = rawCode.toUpperCase();
        for (final a in appointments) {
          if (a.bookingCode.toUpperCase() == codeUpper) return a;
        }
      }
    }

    // Fallback: khớp mã bookingCode xuất hiện trong nội dung thông báo
    final contentUpper = item.content.toUpperCase();
    for (final a in appointments) {
      if (a.bookingCode.isNotEmpty &&
          contentUpper.contains(a.bookingCode.toUpperCase())) {
        return a;
      }
    }
    return null;
  }

  Future<void> _handleNotificationTap(
    BuildContext context,
    WidgetRef ref,
    NotificationItemModel item,
  ) async {
    if (!item.read) {
      // Đánh dấu đã đọc song song, không chặn thao tác mở chi tiết
      ref.read(notificationsListProvider.notifier).markIdsRead(<int>[item.id]);
    }

    MyAppointmentsResponse? appts;
    if (_isAppointmentRelated(item)) {
      try {
        appts = await ref.refresh(myAppointmentsProvider.future);
      } catch (_) {
        appts = ref.read(myAppointmentsProvider).asData?.value;
      }
    } else {
      appts = ref.read(myAppointmentsProvider).asData?.value;
      if (appts == null) {
        try {
          appts = await ref.read(myAppointmentsProvider.future);
        } catch (_) {
          appts = null;
        }
      }
    }
    if (!context.mounted) return;

    final matched = _matchAppointment(
      item,
      appts?.items ?? const <MyAppointmentModel>[],
    );

    if (matched != null) {
      if (matched.isUpcoming) {
        await showQrPassSheet(context, matched.toQrPassData());
      } else {
        await _showPastAppointmentSheet(context, matched);
      }
      return;
    }

    if (_isAppointmentRelated(item)) {
      context.go('/appointments');
    }
  }

  Future<void> _showPastAppointmentSheet(
    BuildContext context,
    MyAppointmentModel item,
  ) {
    final textTheme = Theme.of(context).textTheme;
    final tone = switch (item.status) {
      'DONE' => MsStatusTone.success,
      'CANCELLED' || 'NO_SHOW' => MsStatusTone.error,
      _ => MsStatusTone.info,
    };

    return showModalBottomSheet<void>(
      context: context,
      isScrollControlled: true,
      useSafeArea: true,
      backgroundColor: MsPalette.surface,
      shape: const RoundedRectangleBorder(
        borderRadius: BorderRadius.vertical(top: Radius.circular(16)),
        side: BorderSide(color: MsPalette.border),
      ),
      builder: (sheetCtx) => Padding(
        padding: const EdgeInsets.fromLTRB(20, 16, 20, 24),
        child: Column(
          mainAxisSize: MainAxisSize.min,
          crossAxisAlignment: CrossAxisAlignment.stretch,
          children: [
            Row(
              children: [
                Expanded(
                  child: Text(
                    'Chi tiết lịch hẹn ${item.bookingCode}',
                    style: textTheme.titleLarge,
                  ),
                ),
                IconButton(
                  tooltip: 'Đóng',
                  constraints: const BoxConstraints(
                    minWidth: MsTheme.minTouchSize,
                    minHeight: MsTheme.minTouchSize,
                  ),
                  onPressed: () => Navigator.of(sheetCtx).pop(),
                  icon: const Icon(Icons.close_rounded),
                ),
              ],
            ),
            const SizedBox(height: 8),
            Align(
              alignment: Alignment.centerLeft,
              child: MsStatusBadge(label: item.statusLabelVi, tone: tone),
            ),
            const SizedBox(height: 12),
            MsFlatCard(
              child: Column(
                crossAxisAlignment: CrossAxisAlignment.start,
                children: [
                  Text(item.patientName, style: textTheme.titleMedium),
                  const SizedBox(height: 6),
                  Text(
                    '${ClinicDateUtils.formatFullDate(item.visitDate)}'
                    '${item.workShiftName != null ? " · Buổi ${item.workShiftName}" : ""}',
                    style: textTheme.bodyLarge,
                  ),
                  const SizedBox(height: 4),
                  Text(
                    '${item.specialtyName ?? "Chưa chọn khoa"} · '
                    '${item.doctorName ?? "Phòng khám sắp xếp"}',
                    style: textTheme.bodyMedium,
                  ),
                  if (item.cancelReason != null &&
                      item.cancelReason!.isNotEmpty) ...[
                    const SizedBox(height: 6),
                    Text(
                      'Lý do hủy: ${item.cancelReason}',
                      style: textTheme.bodyMedium?.copyWith(
                        color: MsPalette.error,
                      ),
                    ),
                  ],
                ],
              ),
            ),
            const SizedBox(height: 16),
            MsButton(
              label: 'Mở danh sách Lịch hẹn',
              icon: Icons.event_note_outlined,
              fullWidth: true,
              onPressed: () {
                Navigator.of(sheetCtx).pop();
                context.go('/appointments');
              },
            ),
          ],
        ),
      ),
    );
  }

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final listAsync = ref.watch(notificationsListProvider);
    final items = listAsync.asData?.value ?? const <NotificationItemModel>[];
    final hasUnread = items.any((e) => !e.read);

    return Scaffold(
      appBar: AppBar(
        title: const Text('Thông báo'),
        actions: [
          if (hasUnread)
            Padding(
              padding: const EdgeInsets.only(right: 8),
              child: TextButton.icon(
                onPressed: () async {
                  try {
                    await ref
                        .read(notificationsListProvider.notifier)
                        .markAllRead();
                  } catch (err) {
                    if (!context.mounted) return;
                    ScaffoldMessenger.of(context)
                      ..hideCurrentSnackBar()
                      ..showSnackBar(
                        SnackBar(content: Text(MsApiError.from(err).message)),
                      );
                  }
                },
                icon: const Icon(Icons.done_all_rounded, size: 18),
                label: const Text('Đọc tất cả'),
              ),
            ),
        ],
      ),
      body: SafeArea(
        child: RefreshIndicator(
          color: MsPalette.primary,
          backgroundColor: MsPalette.surface,
          onRefresh: () async {
            ref.invalidate(notificationsListProvider);
            ref.invalidate(unreadNotificationCountProvider);
            await ref.read(notificationsListProvider.future);
          },
          child: listAsync.when(
            loading: () => ListView.separated(
              padding: const EdgeInsets.all(16),
              itemCount: 4,
              separatorBuilder: (_, _) => const SizedBox(height: 10),
              itemBuilder: (_, _) => const MsSkeleton(height: 86),
            ),
            error: (err, _) => ListView(
              padding: const EdgeInsets.all(16),
              children: [
                MsStateView.error(
                  description: MsApiError.from(err).message,
                  onAction: () => ref.invalidate(notificationsListProvider),
                ),
              ],
            ),
            data: (notifications) {
              if (notifications.isEmpty) {
                return ListView(
                  padding: const EdgeInsets.all(16),
                  children: [
                    MsStateView.empty(
                      title: 'Bạn chưa có thông báo nào',
                      description:
                          'Khi có xác nhận lịch hẹn, thay đổi ca khám hoặc lời nhắc từ bác sĩ, thông báo sẽ xuất hiện tại đây.',
                      actionLabel: 'Làm mới',
                      onAction: () =>
                          ref.invalidate(notificationsListProvider),
                    ),
                  ],
                );
              }

              return CustomScrollView(
                physics: const AlwaysScrollableScrollPhysics(),
                slivers: [
                  SliverPadding(
                    padding: const EdgeInsets.all(16),
                    sliver: SliverList.separated(
                      itemCount: notifications.length,
                      separatorBuilder: (_, _) => const SizedBox(height: 10),
                      itemBuilder: (context, index) {
                        final item = notifications[index];
                        final canOpenDetail = _isAppointmentRelated(item);
                        return MsFlatCard(
                          backgroundColor: item.read
                              ? MsPalette.surface
                              : MsPalette.primarySoft,
                          borderColor: item.read
                              ? MsPalette.border
                              : MsPalette.primary,
                          onTap: () =>
                              _handleNotificationTap(context, ref, item),
                          child: Row(
                            crossAxisAlignment: CrossAxisAlignment.start,
                            children: [
                              Container(
                                width: 40,
                                height: 40,
                                decoration: BoxDecoration(
                                  color: MsPalette.primaryTint,
                                  borderRadius: BorderRadius.circular(10),
                                ),
                                child: Icon(
                                  _iconForType(item.type),
                                  color: MsPalette.primary,
                                  size: 20,
                                ),
                              ),
                              const SizedBox(width: 12),
                              Expanded(
                                child: Column(
                                  crossAxisAlignment: CrossAxisAlignment.start,
                                  children: [
                                    Text(
                                      item.content,
                                      style: Theme.of(context)
                                          .textTheme
                                          .bodyLarge
                                          ?.copyWith(
                                            fontWeight: item.read
                                                ? FontWeight.w400
                                                : FontWeight.w600,
                                          ),
                                    ),
                                    const SizedBox(height: 6),
                                    Wrap(
                                      spacing: 10,
                                      runSpacing: 4,
                                      crossAxisAlignment:
                                          WrapCrossAlignment.center,
                                      children: [
                                        Text(
                                          _formatTimestamp(item.createdAt),
                                          style: Theme.of(context)
                                              .textTheme
                                              .bodySmall,
                                        ),
                                        if (canOpenDetail)
                                          Text(
                                            'Xem chi tiết lịch hẹn ›',
                                            style: Theme.of(context)
                                                .textTheme
                                                .labelMedium
                                                ?.copyWith(
                                                  color: MsPalette.primary,
                                                ),
                                          ),
                                      ],
                                    ),
                                  ],
                                ),
                              ),
                              if (!item.read) ...[
                                const SizedBox(width: 8),
                                Container(
                                  margin: const EdgeInsets.only(top: 6),
                                  width: 9,
                                  height: 9,
                                  decoration: const BoxDecoration(
                                    color: MsPalette.primary,
                                    shape: BoxShape.circle,
                                  ),
                                ),
                              ],
                            ],
                          ),
                        );
                      },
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
