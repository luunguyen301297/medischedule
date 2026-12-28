import 'package:flutter/foundation.dart';
import 'package:flutter/material.dart';
import 'package:go_router/go_router.dart';

import '../core/theme/ms_palette.dart';
import '../features/account/presentation/account_tab_screen.dart';
import '../features/account/presentation/profile_screen.dart';
import '../features/appointments/presentation/appointments_tab_screen.dart';
import '../features/assistant/presentation/ai_chat_screen.dart';
import '../features/assistant/presentation/assistant_home_screen.dart';
import '../features/auth/presentation/login_screen.dart';
import '../features/auth/presentation/medi_schedule_logo.dart';
import '../features/auth/presentation/register_screen.dart';
import '../features/auth/state/auth_session_notifier.dart';
import '../features/booking/presentation/booking_wizard_screen.dart';
import '../features/booking/presentation/doctors_directory_screen.dart';
import '../features/notifications/presentation/notifications_screen.dart';
import '../features/records/presentation/records_tab_screen.dart';
import '../features/showcase/presentation/ui_kit_showcase_screen.dart';
import '../features/support/presentation/support_chat_screen.dart';
import 'main_shell_screen.dart';

/// Tạo bộ định tuyến GoRouter với cổng bắt buộc đăng nhập `Login-First` (`AC-01`, `AC-02`).
/// Không còn chế độ Khách (`Guest`): chưa đăng nhập sẽ vào thẳng `/login`.
GoRouter createMsRouter({
  required ValueListenable<AuthSessionState> authListenable,
  bool showDebugTools = true,
}) {
  final rootNavigatorKey = GlobalKey<NavigatorState>(debugLabel: 'rootNav');

  return GoRouter(
    navigatorKey: rootNavigatorKey,
    initialLocation: '/assistant',
    refreshListenable: authListenable,
    redirect: (context, state) {
      final session = authListenable.value;
      final path = state.matchedLocation;

      if (session.status == AuthSessionStatus.checking) {
        return path == '/splash' ? null : '/splash';
      }

      final isPublicAuthRoute = path == '/login' ||
          path == '/register' ||
          (showDebugTools && path == '/showcase');

      if (!session.isAuthenticated) {
        return isPublicAuthRoute ? null : '/login';
      }

      if (path == '/splash' || path == '/login' || path == '/register') {
        return '/assistant';
      }
      return null;
    },
    routes: <RouteBase>[
      GoRoute(
        parentNavigatorKey: rootNavigatorKey,
        path: '/splash',
        builder: (context, state) => const _SessionCheckingScreen(),
      ),
      StatefulShellRoute.indexedStack(
        builder: (context, state, navigationShell) {
          return MainShellScreen(navigationShell: navigationShell);
        },
        branches: <StatefulShellBranch>[
          StatefulShellBranch(
            routes: <RouteBase>[
              GoRoute(
                path: '/assistant',
                builder: (context, state) => const AssistantHomeScreen(),
              ),
            ],
          ),
          StatefulShellBranch(
            routes: <RouteBase>[
              GoRoute(
                path: '/appointments',
                builder: (context, state) => const AppointmentsTabScreen(),
              ),
            ],
          ),
          StatefulShellBranch(
            routes: <RouteBase>[
              GoRoute(
                path: '/records',
                builder: (context, state) => const RecordsTabScreen(),
              ),
            ],
          ),
          StatefulShellBranch(
            routes: <RouteBase>[
              GoRoute(
                path: '/account',
                builder: (context, state) => AccountTabScreen(
                  showDebugTools: showDebugTools,
                ),
              ),
            ],
          ),
        ],
      ),
      GoRoute(
        parentNavigatorKey: rootNavigatorKey,
        path: '/login',
        builder: (context, state) => LoginScreen(
          showBackButton: false,
          showDebugTools: showDebugTools,
        ),
      ),
      GoRoute(
        parentNavigatorKey: rootNavigatorKey,
        path: '/register',
        builder: (context, state) => const RegisterScreen(),
      ),
      GoRoute(
        parentNavigatorKey: rootNavigatorKey,
        path: '/ai-chat',
        builder: (context, state) {
          final qp = state.uri.queryParameters;
          return AiChatScreen(
            initialPrompt: qp['prompt'] ?? '',
            autoSend: qp['autoSend'] == '1',
            enablePatientContext: qp['ctx'] != '0',
          );
        },
      ),
      GoRoute(
        parentNavigatorKey: rootNavigatorKey,
        path: '/support-chat',
        builder: (context, state) => SupportChatScreen(
          initialDraft: state.uri.queryParameters['draft'] ?? '',
        ),
      ),
      GoRoute(
        parentNavigatorKey: rootNavigatorKey,
        path: '/booking',
        builder: (context, state) {
          final qp = state.uri.queryParameters;
          return BookingWizardScreen(
            initialSpecialtyId: int.tryParse(qp['specialtyId'] ?? ''),
            initialDoctorUserId: int.tryParse(qp['doctorUserId'] ?? ''),
            initialDate: qp['date'],
          );
        },
      ),
      GoRoute(
        parentNavigatorKey: rootNavigatorKey,
        path: '/doctors',
        builder: (context, state) => DoctorsDirectoryScreen(
          initialSpecialtyName: state.uri.queryParameters['specialty'],
        ),
      ),
      GoRoute(
        parentNavigatorKey: rootNavigatorKey,
        path: '/notifications',
        builder: (context, state) => const NotificationsScreen(),
      ),
      GoRoute(
        parentNavigatorKey: rootNavigatorKey,
        path: '/account/profile',
        builder: (context, state) => const ProfileScreen(),
      ),
      GoRoute(
        parentNavigatorKey: rootNavigatorKey,
        path: '/showcase',
        builder: (context, state) => const UiKitShowcaseScreen(),
      ),
    ],
  );
}

class _SessionCheckingScreen extends StatelessWidget {
  const _SessionCheckingScreen();

  @override
  Widget build(BuildContext context) {
    return const Scaffold(
      backgroundColor: MsPalette.surface,
      body: Center(
        child: MediScheduleLogoMark(size: 68),
      ),
    );
  }
}
