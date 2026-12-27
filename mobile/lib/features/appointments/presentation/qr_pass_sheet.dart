import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../../core/theme/ms_palette.dart';
import '../../../core/theme/ms_theme.dart';
import '../../../core/utils/clinic_date_utils.dart';
import '../../../shared/widgets/ms_widgets.dart';
import '../models/appointment_models.dart';
import '../state/appointments_providers.dart';

Future<void> showQrPassSheet(BuildContext context, QrPassData pass) {
  return showModalBottomSheet<void>(
    context: context,
    isScrollControlled: true,
    useSafeArea: true,
    backgroundColor: MsPalette.surface,
    shape: const RoundedRectangleBorder(
      borderRadius: BorderRadius.vertical(top: Radius.circular(16)),
      side: BorderSide(color: MsPalette.border),
    ),
    builder: (_) => QrPassSheet(pass: pass),
  );
}

/// Bottom Sheet hiển thị Mã QR Phiếu hẹn Check-in (`AC-14`) & trạng thái Nhắc đến giờ hẹn (`AC-16`).
class QrPassSheet extends ConsumerWidget {
  const QrPassSheet({super.key, required this.pass});

  final QrPassData pass;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final textTheme = Theme.of(context).textTheme;
    final reminderState = ref.watch(appointmentReminderProvider);
    final timeHhMm = pass.expectedTimeHhMm;
    final shiftText = <String>[
      if (pass.workShiftName != null && pass.workShiftName!.isNotEmpty)
        'Buổi ${pass.workShiftName}',
      if (timeHhMm != null) 'Dự kiến $timeHhMm',
    ].join(' · ');

    return SingleChildScrollView(
      padding: const EdgeInsets.fromLTRB(20, 14, 20, 24),
      child: Column(
        mainAxisSize: MainAxisSize.min,
        crossAxisAlignment: CrossAxisAlignment.stretch,
        children: [
          Center(
            child: Container(
              width: 40,
              height: 4,
              decoration: BoxDecoration(
                color: MsPalette.border,
                borderRadius: BorderRadius.circular(2),
              ),
            ),
          ),
          const SizedBox(height: 14),
          Row(
            children: [
              Expanded(
                child: Text(
                  'Mã QR Phiếu hẹn Check-in',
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
          const SizedBox(height: 4),
          Text(
            'Đưa mã QR hoặc đọc mã lịch này tại quầy lễ tân khi đến phòng khám.',
            style: textTheme.bodyMedium,
          ),
          const SizedBox(height: 18),
          MsFlatCard(
            backgroundColor: MsPalette.primarySoft,
            borderColor: MsPalette.border,
            padding: const EdgeInsets.all(18),
            child: Column(
              children: [
                MsQrCodeView(
                  data: pass.bookingCode,
                  size: 192,
                ),
                const SizedBox(height: 14),
                SelectableText(
                  pass.bookingCode,
                  textAlign: TextAlign.center,
                  style: textTheme.headlineSmall?.copyWith(
                    color: MsPalette.primary,
                    letterSpacing: 0.8,
                    fontWeight: FontWeight.w700,
                  ),
                ),
                const SizedBox(height: 10),
                MsButton(
                  label: 'Sao chép mã lịch',
                  variant: MsButtonVariant.secondary,
                  icon: Icons.copy_rounded,
                  onPressed: () async {
                    await Clipboard.setData(
                      ClipboardData(text: pass.bookingCode),
                    );
                    if (!context.mounted) return;
                    ScaffoldMessenger.of(context)
                      ..hideCurrentSnackBar()
                      ..showSnackBar(
                        SnackBar(
                          content: Text(
                            'Đã sao chép mã lịch ${pass.bookingCode}',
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
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                _InfoLine(label: 'Người khám', value: pass.patientName),
                _InfoLine(
                  label: 'Ngày khám',
                  value: ClinicDateUtils.formatFullDate(pass.visitDate),
                ),
                if (shiftText.isNotEmpty)
                  _InfoLine(label: 'Khung giờ', value: shiftText),
                _InfoLine(
                  label: 'Chuyên khoa',
                  value: pass.specialtyName ?? 'Phòng khám tư vấn khi tiếp đón',
                ),
                _InfoLine(
                  label: 'Bác sĩ',
                  value: pass.doctorName ?? 'Phòng khám sắp xếp khi check-in',
                ),
                if (pass.roomName != null && pass.roomName!.isNotEmpty)
                  _InfoLine(label: 'Phòng khám', value: pass.roomName!),
                if (pass.queueNumber != null)
                  _InfoLine(
                    label: 'Số thứ tự',
                    value: 'STT ${pass.queueNumber}',
                    highlight: true,
                  ),
              ],
            ),
          ),
          const SizedBox(height: 12),
          MsFlatCard(
            padding: const EdgeInsets.symmetric(horizontal: 14, vertical: 10),
            child: Row(
              children: [
                const Icon(
                  Icons.alarm_on_outlined,
                  color: MsPalette.primary,
                  size: 22,
                ),
                const SizedBox(width: 10),
                Expanded(
                  child: Column(
                    crossAxisAlignment: CrossAxisAlignment.start,
                    children: [
                      Text(
                        'Nhắc đến giờ hẹn trên thiết bị',
                        style: textTheme.titleSmall,
                      ),
                      Text(
                        reminderState.enabled
                            ? 'Tự động báo trước 24 giờ và 2 giờ khám'
                            : 'Đang tắt lời nhắc trên thiết bị này',
                        style: textTheme.bodySmall,
                      ),
                    ],
                  ),
                ),
                Switch.adaptive(
                  value: reminderState.enabled,
                  activeTrackColor: MsPalette.primary,
                  onChanged: (val) {
                    final notifier =
                        ref.read(appointmentReminderProvider.notifier);
                    notifier.setEnabled(val);
                    if (val) {
                      notifier.scheduleForPass(pass);
                    }
                  },
                ),
              ],
            ),
          ),
        ],
      ),
    );
  }
}

class _InfoLine extends StatelessWidget {
  const _InfoLine({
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
      padding: const EdgeInsets.symmetric(vertical: 5),
      child: Row(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          SizedBox(
            width: 104,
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

/// Thẻ nổi ghim đầu Tab 1 & Tab 2 đúng ngày có lịch khám (`AC-16`).
class TodayAppointmentBanner extends StatelessWidget {
  const TodayAppointmentBanner({super.key, required this.pass});

  final QrPassData pass;

  @override
  Widget build(BuildContext context) {
    final textTheme = Theme.of(context).textTheme;
    final detailParts = <String>[
      if (pass.workShiftName != null && pass.workShiftName!.isNotEmpty)
        'Buổi ${pass.workShiftName}',
      if (pass.expectedTimeHhMm != null) 'Lúc ${pass.expectedTimeHhMm}',
      if (pass.roomName != null && pass.roomName!.isNotEmpty) pass.roomName!,
      if (pass.queueNumber != null) 'STT ${pass.queueNumber}',
    ];

    return MsFlatCard(
      backgroundColor: MsPalette.primarySoft,
      borderColor: MsPalette.primary,
      padding: const EdgeInsets.all(14),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Wrap(
            spacing: 8,
            runSpacing: 6,
            crossAxisAlignment: WrapCrossAlignment.center,
            children: [
              const MsStatusBadge(
                label: 'Hôm nay bạn có lịch khám',
                tone: MsStatusTone.info,
                icon: Icons.notifications_active_outlined,
              ),
              Text(
                pass.bookingCode,
                style: textTheme.labelLarge?.copyWith(
                  color: MsPalette.primary,
                  fontWeight: FontWeight.w700,
                ),
              ),
            ],
          ),
          const SizedBox(height: 8),
          Text(
            pass.doctorName != null && pass.doctorName!.isNotEmpty
                ? '${pass.patientName} · ${pass.doctorName}'
                : pass.patientName,
            style: textTheme.titleMedium,
          ),
          if (detailParts.isNotEmpty) ...[
            const SizedBox(height: 4),
            Text(
              detailParts.join(' · '),
              style: textTheme.bodyMedium,
            ),
          ],
          const SizedBox(height: 12),
          MsButton(
            label: 'Mở Mã QR Check-in tại quầy',
            icon: Icons.qr_code_2_rounded,
            fullWidth: true,
            onPressed: () => showQrPassSheet(context, pass),
          ),
        ],
      ),
    );
  }
}
