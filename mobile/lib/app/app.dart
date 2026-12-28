import 'package:flutter/foundation.dart';
import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';

import '../core/theme/ms_theme.dart';
import '../features/auth/state/auth_session_notifier.dart';
import 'router.dart';

class MediScheduleApp extends ConsumerStatefulWidget {
  const MediScheduleApp({
    super.key,
    this.useGoogleFonts = true,
    this.showDebugTools = kDebugMode,
    this.router,
  });

  final bool useGoogleFonts;
  final bool showDebugTools;
  final GoRouter? router;

  @override
  ConsumerState<MediScheduleApp> createState() => _MediScheduleAppState();
}

class _MediScheduleAppState extends ConsumerState<MediScheduleApp> {
  late final ValueNotifier<AuthSessionState> _authNotifier =
      ValueNotifier<AuthSessionState>(ref.read(authSessionProvider));

  late final GoRouter _router = widget.router ??
      createMsRouter(
        authListenable: _authNotifier,
        showDebugTools: widget.showDebugTools,
      );

  @override
  void dispose() {
    _authNotifier.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    ref.listen<AuthSessionState>(authSessionProvider, (_, next) {
      _authNotifier.value = next;
    });

    return MaterialApp.router(
      title: 'MediSchedule',
      debugShowCheckedModeBanner: false,
      theme: MsTheme.buildLight(useGoogleFonts: widget.useGoogleFonts),
      routerConfig: _router,
      builder: (context, child) {
        if (child == null) return const SizedBox.shrink();
        return LayoutBuilder(
          builder: (context, constraints) {
            // Khi xem trên trình duyệt/Desktop (>= 480dp), bọc trong khung điện thoại chuẩn 430x880
            if (constraints.maxWidth < 480) {
              return child;
            }
            final shellHeight =
                (constraints.maxHeight * 0.95).clamp(560.0, 880.0);
            return ColoredBox(
              color: const Color(0xFFE5ECEF),
              child: Center(
                child: Container(
                  width: 430,
                  height: shellHeight,
                  decoration: BoxDecoration(
                    borderRadius: BorderRadius.circular(32),
                    boxShadow: <BoxShadow>[
                      BoxShadow(
                        color: const Color(0xFF0A3C4B).withValues(alpha: 0.16),
                        blurRadius: 60,
                        offset: const Offset(0, 24),
                      ),
                    ],
                  ),
                  child: ClipRRect(
                    borderRadius: BorderRadius.circular(32),
                    child: MediaQuery(
                      data: MediaQuery.of(context).copyWith(
                        size: Size(430, shellHeight),
                      ),
                      child: child,
                    ),
                  ),
                ),
              ),
            );
          },
        );
      },
    );
  }
}
