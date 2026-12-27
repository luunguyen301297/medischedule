import 'package:flutter/material.dart';
import 'package:go_router/go_router.dart';

import '../features/account/presentation/account_tab_screen.dart';
import '../features/account/presentation/profile_screen.dart';
import '../features/appointments/presentation/appointments_tab_screen.dart';
import '../features/assistant/presentation/assistant_home_screen.dart';
import '../features/auth/presentation/login_screen.dart';
import '../features/auth/presentation/register_screen.dart';
import '../features/booking/presentation/booking_wizard_screen.dart';
import '../features/booking/presentation/doctors_directory_screen.dart';
import '../features/notifications/presentation/notifications_screen.dart';
import '../features/records/presentation/records_tab_screen.dart';
import '../features/showcase/presentation/ui_kit_showcase_screen.dart';
import 'main_shell_screen.dart';

/// Tạo bộ định tuyến GoRouter với 4 nhánh giữ trạng thái độc lập (`StatefulShellRoute.indexedStack`)
/// và các màn hình nghiệp vụ toàn trang cho Lô 1 & Lô 2.
GoRouter createMsRouter({bool showDebugTools = true}) {
  final rootNavigatorKey = GlobalKey<NavigatorState>(debugLabel: 'rootNav');

  return GoRouter(
    navigatorKey: rootNavigatorKey,
    initialLocation: '/assistant',
    routes: <RouteBase>[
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
          showBackButton: true,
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
