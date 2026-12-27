import 'dart:async';

import 'package:dio/dio.dart';
import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:medischedule_app/app/app.dart';
import 'package:medischedule_app/core/network/core_providers.dart';
import 'package:medischedule_app/core/storage/token_storage.dart';
import 'package:medischedule_app/core/theme/ms_palette.dart';
import 'package:medischedule_app/core/theme/ms_theme.dart';
import 'package:medischedule_app/features/account/presentation/account_tab_screen.dart';
import 'package:medischedule_app/features/assistant/data/catalog_repository.dart';
import 'package:medischedule_app/features/assistant/models/specialty_model.dart';
import 'package:medischedule_app/features/showcase/presentation/ui_kit_showcase_screen.dart';
import 'package:medischedule_app/shared/widgets/ms_widgets.dart';

class _StubCatalogRepository implements CatalogRepository {
  _StubCatalogRepository(this._handler);

  Future<List<SpecialtyModel>> Function() _handler;

  set handler(Future<List<SpecialtyModel>> Function() next) => _handler = next;

  @override
  Future<List<SpecialtyModel>> fetchSpecialties() => _handler();
}

void _usePhoneViewport(WidgetTester tester, {Size size = const Size(390, 844)}) {
  tester.view.physicalSize = size;
  tester.view.devicePixelRatio = 1.0;
  addTearDown(() {
    tester.view.resetPhysicalSize();
    tester.view.resetDevicePixelRatio();
  });
}

void main() {
  group('MediSchedule Mobile Foundation Widget Tests (AC-01..AC-05, AC-08)', () {
    testWidgets(
      'AC-01 & AC-02: Mở app chế độ Khách vào thẳng Trợ lý y tế (AI-first), hiện Skeleton rồi tải danh mục chuyên khoa thực',
      (tester) async {
        _usePhoneViewport(tester);
        final completer = Completer<List<SpecialtyModel>>();
        final catalogRepo = _StubCatalogRepository(() => completer.future);

        await tester.pumpWidget(
          ProviderScope(
            overrides: [
              tokenStorageProvider.overrideWithValue(InMemoryTokenStorage()),
              catalogRepositoryProvider.overrideWithValue(catalogRepo),
            ],
            child: const MediScheduleApp(
              useGoogleFonts: false,
              showDebugTools: true,
            ),
          ),
        );

        await tester.pump();

        // AC-01: Khung 4 tab AI-first hiển thị ngay, không ép sang trang login
        expect(find.byType(NavigationBar), findsOneWidget);
        expect(find.text('Trợ lý y tế'), findsWidgets);
        expect(find.text('Lịch hẹn'), findsOneWidget);
        expect(find.text('Hồ sơ khám'), findsOneWidget);
        expect(find.text('Tài khoản'), findsOneWidget);
        expect(find.text('Đặt lịch khám ngay'), findsOneWidget);
        expect(find.text('Tư vấn triệu chứng'), findsOneWidget);

        // AC-02: Đang chờ API -> hiện MsSkeleton ngay trong tầm nhìn đầu tiên
        expect(find.byType(MsSkeleton), findsWidgets);

        // Trả dữ liệu chuyên khoa từ Backend
        completer.complete(const <SpecialtyModel>[
          SpecialtyModel(id: 1, name: 'Da liễu'),
          SpecialtyModel(id: 2, name: 'Nhi khoa'),
        ]);
        await tester.pumpAndSettle();

        expect(find.text('Da liễu'), findsOneWidget);
        expect(find.text('Nhi khoa'), findsOneWidget);
      },
    );

    testWidgets(
      'Chuyên khoa 2x2 tối đa 4 mục/trang: kéo ngang chuyển trang (không hiện mũi tên điều hướng) và bấm Xem tất cả ra đủ toàn bộ chuyên khoa',
      (tester) async {
        _usePhoneViewport(tester);
        final catalogRepo = _StubCatalogRepository(
          () async => const <SpecialtyModel>[
            SpecialtyModel(id: 1, name: 'Da liễu'),
            SpecialtyModel(id: 2, name: 'Nhi khoa'),
            SpecialtyModel(id: 3, name: 'Tim mạch'),
            SpecialtyModel(id: 4, name: 'Nội tổng quát'),
            SpecialtyModel(id: 5, name: 'Tai Mũi Họng'),
            SpecialtyModel(id: 6, name: 'Cơ xương khớp'),
          ],
        );

        await tester.pumpWidget(
          ProviderScope(
            overrides: [
              tokenStorageProvider.overrideWithValue(InMemoryTokenStorage()),
              catalogRepositoryProvider.overrideWithValue(catalogRepo),
            ],
            child: const MediScheduleApp(useGoogleFonts: false),
          ),
        );
        await tester.pumpAndSettle();

        // Trang 1 chỉ hiện 4 chuyên khoa đầu (2x2), không hiện mũi tên điều hướng
        expect(find.text('Da liễu'), findsOneWidget);
        expect(find.text('Nội tổng quát'), findsOneWidget);
        expect(find.text('Tai Mũi Họng'), findsNothing);
        expect(find.byTooltip('Trang chuyên khoa tiếp theo'), findsNothing);
        expect(find.byTooltip('Trang chuyên khoa trước'), findsNothing);

        // Cuộn PageView lên rõ vùng nhìn rồi kéo ngang sang trái để sang Trang 2
        await tester.ensureVisible(find.byType(PageView));
        await tester.pumpAndSettle();
        await tester.drag(find.byType(PageView), const Offset(-320, 0));
        await tester.pumpAndSettle();

        expect(find.text('Tai Mũi Họng'), findsOneWidget);
        expect(find.text('Cơ xương khớp'), findsOneWidget);

        // Kéo ngang sang phải quay lại Trang 1
        await tester.drag(find.byType(PageView), const Offset(320, 0));
        await tester.pumpAndSettle();
        expect(find.text('Da liễu'), findsOneWidget);

        // Bấm "Xem tất cả" hiện đủ toàn bộ 6 chuyên khoa
        await tester.tap(find.text('Xem tất cả'));
        await tester.pumpAndSettle();
        expect(find.text('Tất cả chuyên khoa (6)'), findsOneWidget);
        expect(find.text('Tai Mũi Họng'), findsOneWidget);
        expect(find.text('Cơ xương khớp'), findsOneWidget);
      },
    );

    testWidgets(
      'AC-03: Hiển thị trạng thái rỗng tiếng Việt và nút Tải lại khi danh mục chuyên khoa rỗng',
      (tester) async {
        _usePhoneViewport(tester);
        final catalogRepo =
            _StubCatalogRepository(() async => const <SpecialtyModel>[]);

        await tester.pumpWidget(
          ProviderScope(
            overrides: [
              tokenStorageProvider.overrideWithValue(InMemoryTokenStorage()),
              catalogRepositoryProvider.overrideWithValue(catalogRepo),
            ],
            child: const MediScheduleApp(useGoogleFonts: false),
          ),
        );
        await tester.pumpAndSettle();

        expect(find.text('Chưa có chuyên khoa hoạt động'), findsOneWidget);
        expect(find.text('Tải lại'), findsOneWidget);
      },
    );

    testWidgets(
      'AC-04: Hiển thị thông báo lỗi tiếng Việt và nút Thử lại hoạt động được khi API lỗi',
      (tester) async {
        _usePhoneViewport(tester);
        final catalogRepo = _StubCatalogRepository(() async {
          throw DioException(
            requestOptions: RequestOptions(path: '/public/specialties'),
            type: DioExceptionType.connectionError,
          );
        });

        await tester.pumpWidget(
          ProviderScope(
            overrides: [
              tokenStorageProvider.overrideWithValue(InMemoryTokenStorage()),
              catalogRepositoryProvider.overrideWithValue(catalogRepo),
            ],
            child: const MediScheduleApp(useGoogleFonts: false),
          ),
        );
        await tester.pumpAndSettle();

        expect(find.text('Không kết nối được máy chủ'), findsOneWidget);
        expect(find.text('Thử lại'), findsOneWidget);

        // Khi máy chủ phục hồi, cuộn tới nút Thử lại và bấm tải lại thành công
        catalogRepo.handler = () async => const <SpecialtyModel>[
              SpecialtyModel(id: 10, name: 'Tim mạch'),
            ];
        await tester.ensureVisible(find.text('Thử lại'));
        await tester.pumpAndSettle();
        await tester.tap(find.text('Thử lại'));
        await tester.pumpAndSettle();

        expect(find.text('Tim mạch'), findsOneWidget);
      },
    );

    testWidgets(
      'AC-05: Chế độ Khách chuyển qua Lịch hẹn & Hồ sơ khám hiển thị thẻ hướng dẫn thân thiện',
      (tester) async {
        _usePhoneViewport(tester);
        final catalogRepo =
            _StubCatalogRepository(() async => const <SpecialtyModel>[]);

        await tester.pumpWidget(
          ProviderScope(
            overrides: [
              tokenStorageProvider.overrideWithValue(InMemoryTokenStorage()),
              catalogRepositoryProvider.overrideWithValue(catalogRepo),
            ],
            child: const MediScheduleApp(useGoogleFonts: false),
          ),
        );
        await tester.pumpAndSettle();

        await tester.tap(find.text('Lịch hẹn'));
        await tester.pumpAndSettle();
        expect(find.text('Đăng nhập để quản lý lịch hẹn'), findsOneWidget);

        await tester.tap(find.text('Hồ sơ khám'));
        await tester.pumpAndSettle();
        expect(find.text('Bảo mật hồ sơ sức khỏe cá nhân'), findsOneWidget);
      },
    );

    testWidgets(
      'AC-06: Mở chat UI-only từ action, hiển thị quick replies và chỉ thêm tin nhắn người dùng',
      (tester) async {
        _usePhoneViewport(tester);
        final catalogRepo =
            _StubCatalogRepository(() async => const <SpecialtyModel>[]);

        await tester.pumpWidget(
          ProviderScope(
            overrides: [
              tokenStorageProvider.overrideWithValue(InMemoryTokenStorage()),
              catalogRepositoryProvider.overrideWithValue(catalogRepo),
            ],
            child: const MediScheduleApp(useGoogleFonts: false),
          ),
        );
        await tester.pumpAndSettle();

        await tester.tap(find.text('Tư vấn triệu chứng'));
        await tester.pumpAndSettle();

        expect(find.text('Khoa Cơ xương khớp'), findsOneWidget);
        expect(find.text('Có kèm sưng nhẹ'), findsOneWidget);
        expect(find.text('Xem bác sĩ gợi ý'), findsOneWidget);

        await tester.enterText(find.byType(TextField).last, 'Tôi muốn hỏi thêm');
        await tester.tap(find.byTooltip('Gửi tin nhắn'));
        await tester.pumpAndSettle();

        expect(find.text('Tôi muốn hỏi thêm'), findsOneWidget);
        expect(find.textContaining('Cảm ơn bạn đã chia sẻ'), findsNothing);
        expect(tester.takeException(), isNull);
      },
    );

    testWidgets(
      'AC-08: Giao diện phẳng (elevation = 0), màu nhấn duy nhất #0E7490, nút >= 48dp và không tràn chữ ở textScaler = 1.3 trên cả UI Kit Showcase',
      (tester) async {
        _usePhoneViewport(tester, size: const Size(360, 800));

        final theme = MsTheme.buildLight(useGoogleFonts: false);
        expect(theme.colorScheme.primary, MsPalette.primary);
        expect(theme.colorScheme.secondary, MsPalette.primary);
        expect(theme.cardTheme.elevation, 0);
        expect(theme.appBarTheme.elevation, 0);
        expect(theme.navigationBarTheme.elevation, 0);

        final catalogRepo = _StubCatalogRepository(
          () async => const <SpecialtyModel>[
            SpecialtyModel(id: 1, name: 'Nội tổng quát & Khám sức khỏe'),
          ],
        );

        await tester.pumpWidget(
          MediaQuery(
            data: const MediaQueryData(
              size: Size(360, 800),
              textScaler: TextScaler.linear(1.3),
            ),
            child: ProviderScope(
              overrides: [
                tokenStorageProvider.overrideWithValue(InMemoryTokenStorage()),
                catalogRepositoryProvider.overrideWithValue(catalogRepo),
              ],
              child: const MediScheduleApp(
                useGoogleFonts: false,
                showDebugTools: true,
              ),
            ),
          ),
        );
        await tester.pumpAndSettle();

        // Không có bất kỳ lỗi RenderFlex overflow nào ở Tab 1 khi chữ 130%
        expect(tester.takeException(), isNull);

        // Kiểm tra chiều cao nút chính >= 48dp
        final bookBtnSize =
            tester.getSize(find.widgetWithText(MsButton, 'Đặt lịch khám ngay'));
        expect(bookBtnSize.height, greaterThanOrEqualTo(48));

        // Mở Tab Tài khoản -> cuộn đúng Scrollable của AccountTabScreen tới nút Mở UI Kit Showcase
        await tester.tap(find.text('Tài khoản'));
        await tester.pumpAndSettle();
        expect(tester.takeException(), isNull);

        final accountScrollable = find
            .descendant(
              of: find.byType(AccountTabScreen),
              matching: find.byType(Scrollable),
            )
            .first;
        final showcaseBtn = find.text('Mở UI Kit Showcase');
        await tester.scrollUntilVisible(
          showcaseBtn,
          180,
          scrollable: accountScrollable,
        );
        await tester.pumpAndSettle();
        await tester.tap(showcaseBtn);
        // Màn hình Showcase có minh họa MsButton(isLoading: true) với CircularProgressIndicator xoay liên tục
        await tester.pump();
        await tester.pump(const Duration(milliseconds: 400));

        // Kiểm tra màn hình UI Kit Showcase hiển thị đủ 8 nhóm thành phần và không tràn chữ ở 130% khi cuộn suốt trang
        expect(find.text('UI Kit Showcase'), findsOneWidget);
        expect(find.byType(MsButton), findsWidgets);
        expect(find.byType(MsStatusBadge), findsWidgets);
        expect(tester.takeException(), isNull);

        final showcaseScroll = find
            .descendant(
              of: find.byType(UiKitShowcaseScreen),
              matching: find.byType(Scrollable),
            )
            .first;

        await tester.scrollUntilVisible(
          find.text('08:30 - Ca sáng'),
          200,
          scrollable: showcaseScroll,
        );
        expect(find.byType(MsSelectChip), findsWidgets);
        expect(tester.takeException(), isNull);

        await tester.scrollUntilVisible(
          find.text('Số điện thoại liên hệ'),
          200,
          scrollable: showcaseScroll,
        );
        expect(find.byType(MsTextField), findsWidgets);
        expect(tester.takeException(), isNull);

        await tester.scrollUntilVisible(
          find.text('7 & 8. Khối trạng thái Rỗng & Lỗi (MsStateView)'),
          200,
          scrollable: showcaseScroll,
        );
        expect(find.byType(MsSkeleton), findsWidgets);
        expect(tester.takeException(), isNull);

        await tester.scrollUntilVisible(
          find.text('Không kết nối được máy chủ'),
          200,
          scrollable: showcaseScroll,
        );
        expect(find.byType(MsStateView), findsWidgets);
        expect(tester.takeException(), isNull);
      },
    );
  });
}
