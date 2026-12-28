import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';

import '../../../core/network/api_error.dart';
import '../../../core/theme/ms_palette.dart';
import '../../../core/theme/ms_theme.dart';
import '../../../core/utils/clinic_date_utils.dart';
import '../../../shared/widgets/ms_widgets.dart';
import '../../appointments/models/appointment_models.dart';
import '../data/visit_reviews_repository.dart';
import '../state/visit_reviews_providers.dart';

Future<void> showVisitReviewSheet(
  BuildContext context,
  MyAppointmentModel appointment,
) {
  return showModalBottomSheet<void>(
    context: context,
    isScrollControlled: true,
    useSafeArea: true,
    backgroundColor: MsPalette.surface,
    shape: const RoundedRectangleBorder(
      borderRadius: BorderRadius.vertical(top: Radius.circular(16)),
      side: BorderSide(color: MsPalette.border),
    ),
    builder: (_) => VisitReviewSheet(appointment: appointment),
  );
}

/// Bottom Sheet Đánh giá chất lượng Bác sĩ & Dịch vụ sau lượt khám (`AC-12`).
/// Nếu bệnh nhân chấm `<= 3 sao`, tự động hiển thị lời xin lỗi cầu thị và mời kết nối ngay với Nhân viên CSKH.
class VisitReviewSheet extends ConsumerStatefulWidget {
  const VisitReviewSheet({super.key, required this.appointment});

  final MyAppointmentModel appointment;

  @override
  ConsumerState<VisitReviewSheet> createState() => _VisitReviewSheetState();
}

class _VisitReviewSheetState extends ConsumerState<VisitReviewSheet> {
  final TextEditingController _commentController = TextEditingController();
  int _doctorScore = 5;
  int _serviceScore = 5;
  bool _isSubmitting = false;
  bool _submittedLowScoreFollowUp = false;
  String? _errorText;

  @override
  void dispose() {
    _commentController.dispose();
    super.dispose();
  }

  String _scoreLabel(int score) {
    return switch (score) {
      1 => 'Rất chưa hài lòng',
      2 => 'Chưa hài lòng',
      3 => 'Bình thường',
      4 => 'Hài lòng',
      _ => 'Rất hài lòng',
    };
  }

  Future<void> _submit() async {
    setState(() {
      _isSubmitting = true;
      _errorText = null;
    });

    try {
      await ref.read(visitReviewsRepositoryProvider).createReview(
            appointmentId: widget.appointment.id,
            serviceScore: _serviceScore,
            doctorScore: _doctorScore,
            comment: _commentController.text,
          );
      ref.invalidate(myVisitReviewsProvider);
      if (!mounted) return;

      if (_doctorScore <= 3 || _serviceScore <= 3) {
        setState(() {
          _isSubmitting = false;
          _submittedLowScoreFollowUp = true;
        });
        return;
      }

      Navigator.of(context).pop();
      ScaffoldMessenger.of(context)
        ..hideCurrentSnackBar()
        ..showSnackBar(
          const SnackBar(
            content: Text(
              'Cảm ơn bạn đã gửi đánh giá! Ý kiến của bạn giúp phòng khám phục vụ tốt hơn mỗi ngày.',
            ),
          ),
        );
    } catch (err) {
      if (!mounted) return;
      setState(() {
        _isSubmitting = false;
        _errorText = MsApiError.from(err).message;
      });
    }
  }

  @override
  Widget build(BuildContext context) {
    final textTheme = Theme.of(context).textTheme;
    final a = widget.appointment;

    if (_submittedLowScoreFollowUp) {
      return SingleChildScrollView(
        padding: const EdgeInsets.fromLTRB(20, 18, 20, 26),
        child: Column(
          mainAxisSize: MainAxisSize.min,
          crossAxisAlignment: CrossAxisAlignment.stretch,
          children: [
            const Align(
              alignment: Alignment.centerLeft,
              child: MsStatusBadge(
                label: 'Phòng khám lắng nghe góp ý của bạn',
                tone: MsStatusTone.warning,
                icon: Icons.support_agent_outlined,
              ),
            ),
            const SizedBox(height: 12),
            Text(
              'Cảm ơn bạn đã phản hồi thẳng thắn',
              style: textTheme.titleLarge,
            ),
            const SizedBox(height: 8),
            Text(
              'Chúng tôi rất tiếc vì trải nghiệm lượt khám ${a.bookingCode} chưa trọn vẹn như mong đợi. '
              'Bộ phận Chăm sóc Khách hàng sẵn sàng lắng nghe và hỗ trợ trực tiếp cho bạn ngay bây giờ.',
              style: textTheme.bodyLarge,
            ),
            const SizedBox(height: 18),
            MsButton(
              label: 'Nhắn tin trực tiếp với Nhân viên CSKH',
              icon: Icons.support_agent_rounded,
              fullWidth: true,
              onPressed: () {
                final draft =
                    'Tôi vừa gửi đánh giá cho lượt khám ${a.bookingCode} ngày ${ClinicDateUtils.formatDmy(a.visitDate)} và cần CSKH hỗ trợ thêm.';
                Navigator.of(context).pop();
                context.push(
                  Uri(
                    path: '/support-chat',
                    queryParameters: <String, String>{'draft': draft},
                  ).toString(),
                );
              },
            ),
            const SizedBox(height: 10),
            MsButton(
              label: 'Đóng',
              variant: MsButtonVariant.secondary,
              fullWidth: true,
              onPressed: () => Navigator.of(context).pop(),
            ),
          ],
        ),
      );
    }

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
                    'Đánh giá chất lượng lượt khám',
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
            Text(
              '${a.doctorName ?? "Phòng khám MediSchedule"} · '
              '${ClinicDateUtils.formatDmy(a.visitDate)} (${a.bookingCode})',
              style: textTheme.bodyMedium,
            ),
            const SizedBox(height: 14),
            if (_errorText != null) ...[
              MsFlatCard(
                borderColor: MsPalette.error,
                padding: const EdgeInsets.all(12),
                child: Text(
                  _errorText!,
                  style: const TextStyle(color: MsPalette.error),
                ),
              ),
              const SizedBox(height: 12),
            ],
            MsFlatCard(
              child: Column(
                crossAxisAlignment: CrossAxisAlignment.start,
                children: [
                  Text(
                    '1. Bác sĩ khám & tư vấn',
                    style: textTheme.titleSmall,
                  ),
                  const SizedBox(height: 6),
                  _StarRatingBar(
                    groupLabel: 'Điểm bác sĩ',
                    score: _doctorScore,
                    onChanged: (v) => setState(() => _doctorScore = v),
                  ),
                  Text(
                    _scoreLabel(_doctorScore),
                    style: textTheme.bodySmall?.copyWith(
                      color: MsPalette.primary,
                      fontWeight: FontWeight.w600,
                    ),
                  ),
                  const SizedBox(height: 16),
                  Text(
                    '2. Dịch vụ tiếp đón & chăm sóc',
                    style: textTheme.titleSmall,
                  ),
                  const SizedBox(height: 6),
                  _StarRatingBar(
                    groupLabel: 'Điểm dịch vụ',
                    score: _serviceScore,
                    onChanged: (v) => setState(() => _serviceScore = v),
                  ),
                  Text(
                    _scoreLabel(_serviceScore),
                    style: textTheme.bodySmall?.copyWith(
                      color: MsPalette.primary,
                      fontWeight: FontWeight.w600,
                    ),
                  ),
                ],
              ),
            ),
            const SizedBox(height: 14),
            MsTextField(
              label: 'Chia sẻ thêm cảm nhận của bạn (Tùy chọn)',
              hintText:
                  'Điều bạn hài lòng hoặc điểm phòng khám cần cải thiện...',
              controller: _commentController,
              maxLines: 3,
            ),
            const SizedBox(height: 18),
            MsButton(
              label: 'Gửi đánh giá',
              icon: Icons.send_rounded,
              fullWidth: true,
              isLoading: _isSubmitting,
              onPressed: _submit,
            ),
          ],
        ),
      ),
    );
  }
}

class _StarRatingBar extends StatelessWidget {
  const _StarRatingBar({
    required this.groupLabel,
    required this.score,
    required this.onChanged,
  });

  final String groupLabel;
  final int score;
  final ValueChanged<int> onChanged;

  @override
  Widget build(BuildContext context) {
    return Wrap(
      spacing: 4,
      children: List<Widget>.generate(5, (index) {
        final starValue = index + 1;
        final filled = starValue <= score;
        return IconButton(
          tooltip: '$groupLabel: $starValue sao',
          constraints: const BoxConstraints(
            minWidth: MsTheme.minTouchSize,
            minHeight: MsTheme.minTouchSize,
          ),
          onPressed: () => onChanged(starValue),
          icon: Icon(
            filled ? Icons.star_rounded : Icons.star_border_rounded,
            size: 32,
            color: filled ? const Color(0xFFD97706) : MsPalette.inkSoft,
          ),
        );
      }),
    );
  }
}

