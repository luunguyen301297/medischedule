import 'package:flutter/material.dart';

import 'ms_palette.dart';

/// Token mở rộng cho trạng thái y tế & vùng chọn phẳng của MediSchedule.
@immutable
class MsStatusTokens extends ThemeExtension<MsStatusTokens> {
  const MsStatusTokens({
    required this.primarySoft,
    required this.primaryTint,
    required this.border,
    required this.inkSoft,
    required this.success,
    required this.successSoft,
    required this.warning,
    required this.warningSoft,
    required this.error,
    required this.errorSoft,
  });

  final Color primarySoft;
  final Color primaryTint;
  final Color border;
  final Color inkSoft;
  final Color success;
  final Color successSoft;
  final Color warning;
  final Color warningSoft;
  final Color error;
  final Color errorSoft;

  static const MsStatusTokens light = MsStatusTokens(
    primarySoft: MsPalette.primarySoft,
    primaryTint: MsPalette.primaryTint,
    border: MsPalette.border,
    inkSoft: MsPalette.inkSoft,
    success: MsPalette.success,
    successSoft: MsPalette.successSoft,
    warning: MsPalette.warning,
    warningSoft: MsPalette.warningSoft,
    error: MsPalette.error,
    errorSoft: MsPalette.errorSoft,
  );

  static MsStatusTokens of(BuildContext context) {
    return Theme.of(context).extension<MsStatusTokens>() ?? light;
  }

  @override
  MsStatusTokens copyWith({
    Color? primarySoft,
    Color? primaryTint,
    Color? border,
    Color? inkSoft,
    Color? success,
    Color? successSoft,
    Color? warning,
    Color? warningSoft,
    Color? error,
    Color? errorSoft,
  }) {
    return MsStatusTokens(
      primarySoft: primarySoft ?? this.primarySoft,
      primaryTint: primaryTint ?? this.primaryTint,
      border: border ?? this.border,
      inkSoft: inkSoft ?? this.inkSoft,
      success: success ?? this.success,
      successSoft: successSoft ?? this.successSoft,
      warning: warning ?? this.warning,
      warningSoft: warningSoft ?? this.warningSoft,
      error: error ?? this.error,
      errorSoft: errorSoft ?? this.errorSoft,
    );
  }

  @override
  MsStatusTokens lerp(ThemeExtension<MsStatusTokens>? other, double t) {
    if (other is! MsStatusTokens) return this;
    return MsStatusTokens(
      primarySoft: Color.lerp(primarySoft, other.primarySoft, t)!,
      primaryTint: Color.lerp(primaryTint, other.primaryTint, t)!,
      border: Color.lerp(border, other.border, t)!,
      inkSoft: Color.lerp(inkSoft, other.inkSoft, t)!,
      success: Color.lerp(success, other.success, t)!,
      successSoft: Color.lerp(successSoft, other.successSoft, t)!,
      warning: Color.lerp(warning, other.warning, t)!,
      warningSoft: Color.lerp(warningSoft, other.warningSoft, t)!,
      error: Color.lerp(error, other.error, t)!,
      errorSoft: Color.lerp(errorSoft, other.errorSoft, t)!,
    );
  }
}
