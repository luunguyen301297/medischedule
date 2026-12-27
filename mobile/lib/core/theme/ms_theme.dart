import 'package:flutter/material.dart';
import 'package:google_fonts/google_fonts.dart';

import 'ms_palette.dart';
import 'ms_status_tokens.dart';

/// ThemeData duy nhất của MediSchedule Mobile:
/// - Phẳng tuyệt đối (`elevation: 0`, không `surfaceTintColor`, không bóng đổ)
/// - Một màu nhấn Cyan y tế (`#0E7490`)
/// - Phông chữ `Be Vietnam Pro`, vùng chạm tối thiểu `48dp`.
abstract final class MsTheme {
  static const double radiusSm = 6;
  static const double radiusMd = 8;
  static const double radiusLg = 12;
  static const double minTouchSize = 48;

  static TextTheme _applyBeVietnamPro(TextTheme base) {
    TextStyle? mapStyle(TextStyle? style) =>
        style == null ? null : GoogleFonts.beVietnamPro(textStyle: style);
    return base.copyWith(
      headlineMedium: mapStyle(base.headlineMedium),
      headlineSmall: mapStyle(base.headlineSmall),
      titleLarge: mapStyle(base.titleLarge),
      titleMedium: mapStyle(base.titleMedium),
      titleSmall: mapStyle(base.titleSmall),
      bodyLarge: mapStyle(base.bodyLarge),
      bodyMedium: mapStyle(base.bodyMedium),
      bodySmall: mapStyle(base.bodySmall),
      labelLarge: mapStyle(base.labelLarge),
      labelMedium: mapStyle(base.labelMedium),
    );
  }

  static ThemeData buildLight({bool useGoogleFonts = true}) {
    const colorScheme = ColorScheme.light(
      primary: MsPalette.primary,
      onPrimary: MsPalette.onPrimary,
      primaryContainer: MsPalette.primarySoft,
      onPrimaryContainer: MsPalette.ink,
      secondary: MsPalette.primary,
      onSecondary: MsPalette.onPrimary,
      secondaryContainer: MsPalette.primaryTint,
      onSecondaryContainer: MsPalette.ink,
      surface: MsPalette.surface,
      onSurface: MsPalette.ink,
      onSurfaceVariant: MsPalette.inkSoft,
      error: MsPalette.error,
      onError: MsPalette.onPrimary,
      errorContainer: MsPalette.errorSoft,
      onErrorContainer: MsPalette.error,
      outline: MsPalette.border,
      outlineVariant: MsPalette.border,
      shadow: Colors.transparent,
      scrim: Color(0x660F2A33),
      surfaceTint: Colors.transparent,
    );

    const baseText = TextTheme(
      headlineMedium: TextStyle(
        fontSize: 24,
        fontWeight: FontWeight.w600,
        color: MsPalette.ink,
        height: 1.3,
      ),
      headlineSmall: TextStyle(
        fontSize: 20,
        fontWeight: FontWeight.w600,
        color: MsPalette.ink,
        height: 1.35,
      ),
      titleLarge: TextStyle(
        fontSize: 18,
        fontWeight: FontWeight.w600,
        color: MsPalette.ink,
        height: 1.35,
      ),
      titleMedium: TextStyle(
        fontSize: 16,
        fontWeight: FontWeight.w600,
        color: MsPalette.ink,
        height: 1.4,
      ),
      titleSmall: TextStyle(
        fontSize: 14,
        fontWeight: FontWeight.w600,
        color: MsPalette.ink,
        height: 1.4,
      ),
      bodyLarge: TextStyle(
        fontSize: 15,
        fontWeight: FontWeight.w400,
        color: MsPalette.ink,
        height: 1.45,
      ),
      bodyMedium: TextStyle(
        fontSize: 14,
        fontWeight: FontWeight.w400,
        color: MsPalette.inkSoft,
        height: 1.45,
      ),
      bodySmall: TextStyle(
        fontSize: 13,
        fontWeight: FontWeight.w400,
        color: MsPalette.inkSoft,
        height: 1.4,
      ),
      labelLarge: TextStyle(
        fontSize: 15,
        fontWeight: FontWeight.w600,
        color: MsPalette.ink,
        height: 1.3,
      ),
      labelMedium: TextStyle(
        fontSize: 13,
        fontWeight: FontWeight.w600,
        color: MsPalette.inkSoft,
        height: 1.3,
      ),
    );

    final TextTheme textTheme =
        useGoogleFonts ? _applyBeVietnamPro(baseText) : baseText;

    final flatShape = RoundedRectangleBorder(
      borderRadius: BorderRadius.circular(radiusMd),
      side: const BorderSide(color: MsPalette.border),
    );

    return ThemeData(
      useMaterial3: true,
      colorScheme: colorScheme,
      scaffoldBackgroundColor: MsPalette.surface,
      canvasColor: MsPalette.surface,
      shadowColor: Colors.transparent,
      splashColor: MsPalette.primaryTint,
      highlightColor: MsPalette.primaryTint.withValues(alpha: 0.6),
      dividerColor: MsPalette.border,
      materialTapTargetSize: MaterialTapTargetSize.padded,
      textTheme: textTheme,
      extensions: const <ThemeExtension<dynamic>>[MsStatusTokens.light],
      appBarTheme: AppBarTheme(
        backgroundColor: MsPalette.surface,
        foregroundColor: MsPalette.ink,
        elevation: 0,
        scrolledUnderElevation: 0,
        shadowColor: Colors.transparent,
        surfaceTintColor: Colors.transparent,
        centerTitle: false,
        titleTextStyle: textTheme.titleLarge,
        shape: const Border(
          bottom: BorderSide(color: MsPalette.border),
        ),
      ),
      cardTheme: CardThemeData(
        color: MsPalette.surface,
        elevation: 0,
        shadowColor: Colors.transparent,
        surfaceTintColor: Colors.transparent,
        margin: EdgeInsets.zero,
        shape: flatShape,
      ),
      dividerTheme: const DividerThemeData(
        color: MsPalette.border,
        thickness: 1,
        space: 1,
      ),
      navigationBarTheme: NavigationBarThemeData(
        backgroundColor: MsPalette.surface,
        elevation: 0,
        shadowColor: Colors.transparent,
        surfaceTintColor: Colors.transparent,
        indicatorColor: MsPalette.primaryTint,
        height: 68,
        labelBehavior: NavigationDestinationLabelBehavior.alwaysShow,
        iconTheme: WidgetStateProperty.resolveWith((states) {
          final selected = states.contains(WidgetState.selected);
          return IconThemeData(
            color: selected ? MsPalette.primary : MsPalette.inkSoft,
            size: 24,
          );
        }),
        labelTextStyle: WidgetStateProperty.resolveWith((states) {
          final selected = states.contains(WidgetState.selected);
          return (textTheme.labelMedium ?? const TextStyle()).copyWith(
            fontSize: 12.5,
            fontWeight: selected ? FontWeight.w600 : FontWeight.w500,
            color: selected ? MsPalette.primary : MsPalette.inkSoft,
          );
        }),
      ),
      filledButtonTheme: FilledButtonThemeData(
        style: ButtonStyle(
          elevation: const WidgetStatePropertyAll(0),
          shadowColor: const WidgetStatePropertyAll(Colors.transparent),
          minimumSize: const WidgetStatePropertyAll(Size(64, minTouchSize)),
          padding: const WidgetStatePropertyAll(
            EdgeInsets.symmetric(horizontal: 18, vertical: 12),
          ),
          shape: WidgetStatePropertyAll(
            RoundedRectangleBorder(
              borderRadius: BorderRadius.circular(radiusMd),
            ),
          ),
          backgroundColor: WidgetStateProperty.resolveWith((states) {
            if (states.contains(WidgetState.disabled)) {
              return MsPalette.border;
            }
            if (states.contains(WidgetState.pressed)) {
              return MsPalette.primaryActive;
            }
            if (states.contains(WidgetState.hovered)) {
              return MsPalette.primaryHover;
            }
            return MsPalette.primary;
          }),
          foregroundColor: WidgetStateProperty.resolveWith((states) {
            if (states.contains(WidgetState.disabled)) {
              return MsPalette.inkSoft;
            }
            return MsPalette.onPrimary;
          }),
          textStyle: WidgetStatePropertyAll(textTheme.labelLarge),
        ),
      ),
      outlinedButtonTheme: OutlinedButtonThemeData(
        style: ButtonStyle(
          elevation: const WidgetStatePropertyAll(0),
          shadowColor: const WidgetStatePropertyAll(Colors.transparent),
          minimumSize: const WidgetStatePropertyAll(Size(64, minTouchSize)),
          padding: const WidgetStatePropertyAll(
            EdgeInsets.symmetric(horizontal: 18, vertical: 12),
          ),
          backgroundColor: WidgetStateProperty.resolveWith((states) {
            if (states.contains(WidgetState.pressed) ||
                states.contains(WidgetState.hovered)) {
              return MsPalette.primarySoft;
            }
            return MsPalette.surface;
          }),
          foregroundColor: WidgetStateProperty.resolveWith((states) {
            if (states.contains(WidgetState.disabled)) {
              return MsPalette.inkSoft.withValues(alpha: 0.6);
            }
            return MsPalette.ink;
          }),
          side: WidgetStateProperty.resolveWith((states) {
            if (states.contains(WidgetState.focused) ||
                states.contains(WidgetState.pressed)) {
              return const BorderSide(color: MsPalette.primary, width: 1.5);
            }
            return const BorderSide(color: MsPalette.border);
          }),
          shape: WidgetStatePropertyAll(
            RoundedRectangleBorder(
              borderRadius: BorderRadius.circular(radiusMd),
            ),
          ),
          textStyle: WidgetStatePropertyAll(textTheme.labelLarge),
        ),
      ),
      inputDecorationTheme: InputDecorationTheme(
        filled: true,
        fillColor: MsPalette.surface,
        contentPadding: const EdgeInsets.symmetric(
          horizontal: 14,
          vertical: 14,
        ),
        hintStyle: textTheme.bodyMedium,
        errorStyle: (textTheme.bodySmall ?? const TextStyle()).copyWith(
          color: MsPalette.error,
        ),
        enabledBorder: OutlineInputBorder(
          borderRadius: BorderRadius.circular(radiusMd),
          borderSide: const BorderSide(color: MsPalette.border),
        ),
        disabledBorder: OutlineInputBorder(
          borderRadius: BorderRadius.circular(radiusMd),
          borderSide: const BorderSide(color: MsPalette.border),
        ),
        focusedBorder: OutlineInputBorder(
          borderRadius: BorderRadius.circular(radiusMd),
          borderSide: const BorderSide(color: MsPalette.primary, width: 1.5),
        ),
        errorBorder: OutlineInputBorder(
          borderRadius: BorderRadius.circular(radiusMd),
          borderSide: const BorderSide(color: MsPalette.error),
        ),
        focusedErrorBorder: OutlineInputBorder(
          borderRadius: BorderRadius.circular(radiusMd),
          borderSide: const BorderSide(color: MsPalette.error, width: 1.5),
        ),
      ),
      bottomSheetTheme: BottomSheetThemeData(
        backgroundColor: MsPalette.surface,
        elevation: 0,
        modalElevation: 0,
        shadowColor: Colors.transparent,
        surfaceTintColor: Colors.transparent,
        shape: const RoundedRectangleBorder(
          borderRadius: BorderRadius.vertical(top: Radius.circular(radiusLg)),
          side: BorderSide(color: MsPalette.border),
        ),
      ),
      dialogTheme: DialogThemeData(
        backgroundColor: MsPalette.surface,
        elevation: 0,
        shadowColor: Colors.transparent,
        surfaceTintColor: Colors.transparent,
        shape: flatShape,
      ),
      snackBarTheme: SnackBarThemeData(
        backgroundColor: MsPalette.ink,
        contentTextStyle: (textTheme.bodyMedium ?? const TextStyle()).copyWith(
          color: MsPalette.onPrimary,
        ),
        elevation: 0,
        behavior: SnackBarBehavior.floating,
        shape: RoundedRectangleBorder(
          borderRadius: BorderRadius.circular(radiusMd),
        ),
      ),
    );
  }
}
