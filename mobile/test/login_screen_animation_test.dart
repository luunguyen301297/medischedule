import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:medischedule_app/core/network/core_providers.dart';
import 'package:medischedule_app/core/storage/token_storage.dart';
import 'package:medischedule_app/core/theme/ms_theme.dart';
import 'package:medischedule_app/features/auth/presentation/login_screen.dart';
import 'package:medischedule_app/features/auth/presentation/medi_schedule_logo.dart';

void main() {
  group('LoginScreen Choreography & Micro-interactions', () {
    testWidgets(
      'Kiểm chứng chuỗi chuyển động 3 pha: Splash giữa màn hình -> Trượt đồng bộ -> Stagger nội dung + Validate Shake + Replay',
      (tester) async {
        tester.view.physicalSize = const Size(430, 880);
        tester.view.devicePixelRatio = 1.0;
        addTearDown(() {
          tester.view.resetPhysicalSize();
          tester.view.resetDevicePixelRatio();
        });

        await tester.pumpWidget(
          ProviderScope(
            overrides: [
              tokenStorageProvider.overrideWithValue(InMemoryTokenStorage()),
            ],
            child: MaterialApp(
              debugShowCheckedModeBanner: false,
              theme: MsTheme.buildLight(useGoogleFonts: false),
              home: const LoginScreen(showBackButton: false),
            ),
          ),
        );

        // Bắt đầu sau post-frame delay (80ms) + 450ms -> Đang ở Pha 1 (Splash giữa màn hình)
        await tester.pump(const Duration(milliseconds: 100));
        await tester.pump(const Duration(milliseconds: 450));

        final splashLogoCenter =
            tester.getCenter(find.byType(MediScheduleLogoMark));
        // Ở Pha 1, logo nằm gần chính giữa màn hình dọc (880 * 0.48 ~ 422, logo ở phần trên cụm ~ 380)
        expect(splashLogoCenter.dy, greaterThan(300));
        expect(splashLogoCenter.dy, lessThan(470));

        // Tiến tới hoàn tất chuỗi 1600ms
        await tester.pump(const Duration(milliseconds: 1200));
        await tester.pumpAndSettle();

        // Ở Pha cuối, logo đã trượt mượt lên vùng Header phía trên (dy < 150)
        final headerLogoCenter =
            tester.getCenter(find.byType(MediScheduleLogoMark));
        expect(headerLogoCenter.dy, lessThan(150));

        // Toàn bộ thành phần form hiển thị đầy đủ, không lỗi overflow
        expect(find.text('Chào mừng trở lại'), findsOneWidget);
        expect(find.text('Đăng nhập để đặt lịch khám & xem hồ sơ'), findsOneWidget);
        expect(find.text('Email hoặc số điện thoại'), findsOneWidget);
        expect(find.text('Mật khẩu'), findsOneWidget);
        expect(find.text('Tiếp tục với Google'), findsOneWidget);
        expect(tester.takeException(), isNull);

        // Kiểm chứng validate rỗng + mật khẩu ngắn kích hoạt thông báo lỗi
        await tester.tap(find.text('Đăng nhập'));
        await tester.pump();
        await tester.pump(const Duration(milliseconds: 350));

        expect(
          find.text('Vui lòng nhập email hoặc số điện thoại.'),
          findsOneWidget,
        );
        expect(
          find.text('Vui lòng nhập mật khẩu (tối thiểu 6 ký tự).'),
          findsOneWidget,
        );

        // Kiểm chứng nút ẩn / hiện mật khẩu
        expect(find.byTooltip('Hiện mật khẩu'), findsOneWidget);
        await tester.tap(find.byTooltip('Hiện mật khẩu'));
        await tester.pump();
        expect(find.byTooltip('Ẩn mật khẩu'), findsOneWidget);

        // Kiểm chứng nút Replay đưa logo tức thời về vùng Splash giữa màn hình mà không trượt lùi lỗi
        await tester.tap(find.byTooltip('Xem lại hiệu ứng mở màn'));
        await tester.pump(const Duration(milliseconds: 100));
        final replayedLogoCenter =
            tester.getCenter(find.byType(MediScheduleLogoMark));
        expect(replayedLogoCenter.dy, greaterThan(300));

        await tester.pump(const Duration(milliseconds: 1700));
        await tester.pumpAndSettle();
        expect(tester.takeException(), isNull);
      },
    );
  });
}
