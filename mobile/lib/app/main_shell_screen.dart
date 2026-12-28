import 'dart:async';

import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';

import '../core/theme/ms_palette.dart';
import '../features/appointments/state/appointments_providers.dart';
import '../features/auth/state/auth_session_notifier.dart';
import '../features/notifications/state/notifications_providers.dart';

/// Khung giao diện chính chứa thanh điều hướng đáy 4 Tab cố định (`US-01`, `US-02`).
class MainShellScreen extends ConsumerStatefulWidget {
  const MainShellScreen({
    super.key,
    required this.navigationShell,
  });

  final StatefulNavigationShell navigationShell;

  @override
  ConsumerState<MainShellScreen> createState() => _MainShellScreenState();
}

class _MainShellScreenState extends ConsumerState<MainShellScreen>
    with WidgetsBindingObserver {
  Timer? _syncTimer;

  bool get _isTestEnv =>
      WidgetsBinding.instance.runtimeType.toString().contains('Test');

  @override
  void initState() {
    super.initState();
    WidgetsBinding.instance.addObserver(this);
    if (!_isTestEnv) {
      _syncTimer = Timer.periodic(const Duration(seconds: 12), (_) {
        _syncLiveStatus();
      });
    }
  }

  @override
  void didChangeAppLifecycleState(AppLifecycleState state) {
    if (state == AppLifecycleState.resumed && !_isTestEnv) {
      _syncLiveStatus();
    }
  }

  @override
  void dispose() {
    _syncTimer?.cancel();
    WidgetsBinding.instance.removeObserver(this);
    super.dispose();
  }

  void _syncLiveStatus() {
    if (!mounted) return;
    final session = ref.read(authSessionProvider);
    if (!session.isAuthenticated) return;
    ref.invalidate(unreadNotificationCountProvider);
    ref.invalidate(notificationsListProvider);
    ref.invalidate(myAppointmentsProvider);
  }

  void _onDestinationSelected(int index) {
    if (index == 1 && !_isTestEnv) {
      _syncLiveStatus();
    }
    widget.navigationShell.goBranch(
      index,
      initialLocation: index == widget.navigationShell.currentIndex,
    );
  }

  @override
  Widget build(BuildContext context) {
    return Scaffold(
      body: widget.navigationShell,
      bottomNavigationBar: DecoratedBox(
        decoration: const BoxDecoration(
          color: MsPalette.surface,
          border: Border(top: BorderSide(color: MsPalette.border)),
        ),
        child: NavigationBar(
          selectedIndex: widget.navigationShell.currentIndex,
          onDestinationSelected: _onDestinationSelected,
          indicatorColor: const Color(0xFFEAF5F7),
          destinations: const <NavigationDestination>[
            NavigationDestination(
              icon: Icon(Icons.auto_awesome_outlined),
              selectedIcon: Icon(Icons.auto_awesome),
              label: 'Trợ lý AI',
            ),
            NavigationDestination(
              icon: Icon(Icons.calendar_today_outlined),
              selectedIcon: Icon(Icons.calendar_today),
              label: 'Lịch hẹn',
            ),
            NavigationDestination(
              icon: Icon(Icons.folder_outlined),
              selectedIcon: Icon(Icons.folder),
              label: 'Hồ sơ',
            ),
            NavigationDestination(
              icon: Icon(Icons.person_outline),
              selectedIcon: Icon(Icons.person),
              label: 'Tài khoản',
            ),
          ],
        ),
      ),
    );
  }
}
