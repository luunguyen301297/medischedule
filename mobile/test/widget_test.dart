import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:medischedule_app/app/app.dart';
import 'package:medischedule_app/core/network/core_providers.dart';
import 'package:medischedule_app/core/storage/token_storage.dart';
import 'package:medischedule_app/core/theme/ms_palette.dart';
import 'package:medischedule_app/core/theme/ms_theme.dart';
import 'package:medischedule_app/features/account/presentation/account_tab_screen.dart';
import 'package:medischedule_app/features/appointments/data/appointments_repository.dart';
import 'package:medischedule_app/features/appointments/models/appointment_models.dart';
import 'package:medischedule_app/features/assistant/data/ai_care_repository.dart';
import 'package:medischedule_app/features/assistant/models/ai_care_models.dart';
import 'package:medischedule_app/features/auth/data/auth_repository.dart';
import 'package:medischedule_app/features/auth/models/auth_models.dart';
import 'package:medischedule_app/features/notifications/data/notifications_repository.dart';
import 'package:medischedule_app/features/notifications/models/notification_models.dart';
import 'package:medischedule_app/features/reviews/data/visit_reviews_repository.dart';
import 'package:medischedule_app/features/reviews/models/visit_review_model.dart';
import 'package:medischedule_app/features/showcase/presentation/ui_kit_showcase_screen.dart';
import 'package:medischedule_app/features/support/data/support_repository.dart';
import 'package:medischedule_app/features/support/models/support_models.dart';
import 'package:medischedule_app/shared/widgets/ms_widgets.dart';

class _StubAuthRepo implements AuthRepository {
  static const UserModel patient = UserModel(
    id: 101,
    email: 'benhnhan.qa@medischedule.local',
    fullName: 'Phạm Minh Khôi',
    phone: '0909888777',
    role: 'PATIENT',
  );

  @override
  Future<UserModel> fetchMe() async => patient;

  @override
  Future<TokenResponseModel> login({
    required String login,
    required String password,
  }) async {
    return const TokenResponseModel(
      accessToken: 'jwt-patient-101',
      mfaRequired: false,
      user: patient,
    );
  }

  @override
  Future<TokenResponseModel> register({
    required String fullName,
    required String email,
    required String phone,
    required String password,
  }) async {
    return const TokenResponseModel(
      accessToken: 'jwt-patient-101',
      mfaRequired: false,
      user: patient,
    );
  }
}

class _StubAiCareRepo implements AiCareRepository {
  const _StubAiCareRepo();

  @override
  Future<PatientCareSummaryModel> fetchPatientCareSummary() async {
    return const PatientCareSummaryModel(
      latestDiagnosis: 'Viêm họng cấp',
      latestVisitDate: '2026-12-25',
      activeDrugNames: <String>['Paracetamol 500mg'],
    );
  }

  @override
  Future<ClinicContactInfoModel> fetchClinicContact() async =>
      ClinicContactInfoModel.fallback;

  @override
  Stream<AiStreamChunk> streamChat({
    required List<AiHistoryMessage> messages,
    required bool usePatientContext,
    String? imageBase64,
  }) async* {
    yield const AiStreamChunk.done(
      AiChatReplyModel(
        reply: 'Tôi đã ghi nhận thông tin của bạn.',
      ),
    );
  }
}

class _StubSupportRepo implements SupportRepository {
  const _StubSupportRepo();

  @override
  Future<SupportThreadModel> fetchThread({int? before}) async {
    return const SupportThreadModel(
      conversation: null,
      messages: <SupportMessageModel>[],
    );
  }

  @override
  Future<SupportMessageModel> sendMessage(String body) async {
    return SupportMessageModel(
      id: 1,
      sender: 'CUSTOMER',
      body: body,
      createdAt: '2026-12-27T08:00:00Z',
    );
  }

  @override
  Future<void> markRead() async {}

  @override
  Stream<SupportMessageModel> subscribeRealtimeMessages() =>
      const Stream<SupportMessageModel>.empty();
}

class _StubAppointmentsRepo implements AppointmentsRepository {
  const _StubAppointmentsRepo();

  @override
  Future<MyAppointmentsResponse> fetchMyAppointments() async {
    return const MyAppointmentsResponse(
      cancelBeforeHours: 4,
      people: <MyPersonModel>[],
      items: <MyAppointmentModel>[],
    );
  }

  @override
  Future<MyAppointmentModel> cancelAppointment({
    required int id,
    required String reason,
  }) =>
      throw UnimplementedError();

  @override
  Future<MyAppointmentModel> rescheduleAppointment({
    required int id,
    required String date,
    required int workShiftId,
    int? specialtyId,
    int? doctorUserId,
  }) =>
      throw UnimplementedError();
}

class _StubReviewsRepo implements VisitReviewsRepository {
  const _StubReviewsRepo();

  @override
  Future<List<VisitReviewModel>> fetchMyReviews() async =>
      const <VisitReviewModel>[];

  @override
  Future<VisitReviewModel> createReview({
    required int appointmentId,
    required int serviceScore,
    required int doctorScore,
    String? comment,
  }) =>
      throw UnimplementedError();
}

class _StubNotificationsRepo implements NotificationsRepository {
  const _StubNotificationsRepo();

  @override
  Future<int> fetchUnreadCount() async => 0;

  @override
  Future<List<NotificationItemModel>> fetchNotifications({
    int page = 0,
    int size = 30,
  }) async =>
      const <NotificationItemModel>[];

  @override
  Future<void> markRead(List<int> ids) async {}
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
  group('MediSchedule Mobile Foundation & UI Kit Tests (Login-First + AI-First)', () {
    testWidgets(
      'Chưa đăng nhập mở app vào thẳng màn hình Đăng nhập (Login-First)',
      (tester) async {
        _usePhoneViewport(tester);

        await tester.pumpWidget(
          ProviderScope(
            overrides: [
              tokenStorageProvider.overrideWithValue(InMemoryTokenStorage()),
              authRepositoryProvider.overrideWithValue(_StubAuthRepo()),
            ],
            child: const MediScheduleApp(
              useGoogleFonts: false,
              showDebugTools: false,
            ),
          ),
        );

        await tester.pump(const Duration(milliseconds: 100));
        await tester.pump(const Duration(milliseconds: 1800));

        expect(find.byType(NavigationBar), findsNothing);
        expect(find.text('Chào mừng trở lại'), findsOneWidget);
        expect(find.text('Đăng ký ngay'), findsOneWidget);
      },
    );

    testWidgets(
      'Đã đăng nhập vào thẳng khung 4 Tab AI-First thuần túy (không còn Chuyên khoa khám & Mô tả triệu chứng tĩnh)',
      (tester) async {
        _usePhoneViewport(tester);

        await tester.pumpWidget(
          ProviderScope(
            overrides: [
              tokenStorageProvider.overrideWithValue(
                InMemoryTokenStorage('jwt-patient-101'),
              ),
              authRepositoryProvider.overrideWithValue(_StubAuthRepo()),
              aiCareRepositoryProvider
                  .overrideWithValue(const _StubAiCareRepo()),
              supportRepositoryProvider
                  .overrideWithValue(const _StubSupportRepo()),
              appointmentsRepositoryProvider
                  .overrideWithValue(const _StubAppointmentsRepo()),
              visitReviewsRepositoryProvider
                  .overrideWithValue(const _StubReviewsRepo()),
              notificationsRepositoryProvider
                  .overrideWithValue(const _StubNotificationsRepo()),
            ],
            child: const MediScheduleApp(
              useGoogleFonts: false,
              showDebugTools: true,
            ),
          ),
        );
        await tester.pumpAndSettle();

        expect(find.byType(NavigationBar), findsOneWidget);
        expect(find.text('Trợ lý AI'), findsWidgets);
        expect(find.text('Lịch hẹn'), findsOneWidget);
        expect(find.text('Hồ sơ'), findsOneWidget);
        expect(find.text('Tài khoản'), findsOneWidget);

        // Đã bỏ hẳn khối Chuyên khoa khám & Mô tả triệu chứng tĩnh
        expect(find.text('Chuyên khoa khám'), findsNothing);
        expect(find.text('Xem tất cả'), findsNothing);
        expect(find.text('Tư vấn triệu chứng'), findsNothing);

        // Hiện badge đồng bộ hồ sơ & pill từ đơn thuốc đang dùng
        expect(find.text('Đã đồng bộ hồ sơ sức khỏe'), findsOneWidget);
        expect(find.textContaining('Paracetamol 500mg'), findsWidgets);
      },
    );

    testWidgets(
      'Giao diện phẳng (elevation = 0), màu nhấn duy nhất #0E7490, nút >= 48dp và không tràn chữ ở textScaler = 1.3 trên cả Home & UI Kit Showcase',
      (tester) async {
        _usePhoneViewport(tester, size: const Size(360, 800));

        final theme = MsTheme.buildLight(useGoogleFonts: false);
        expect(theme.colorScheme.primary, MsPalette.primary);
        expect(theme.colorScheme.secondary, MsPalette.primary);
        expect(theme.cardTheme.elevation, 0);
        expect(theme.appBarTheme.elevation, 0);
        expect(theme.navigationBarTheme.elevation, 0);

        await tester.pumpWidget(
          MediaQuery(
            data: const MediaQueryData(
              size: Size(360, 800),
              textScaler: TextScaler.linear(1.3),
            ),
            child: ProviderScope(
              overrides: [
                tokenStorageProvider.overrideWithValue(
                  InMemoryTokenStorage('jwt-patient-101'),
                ),
                authRepositoryProvider.overrideWithValue(_StubAuthRepo()),
                aiCareRepositoryProvider
                    .overrideWithValue(const _StubAiCareRepo()),
                supportRepositoryProvider
                    .overrideWithValue(const _StubSupportRepo()),
                appointmentsRepositoryProvider
                    .overrideWithValue(const _StubAppointmentsRepo()),
                visitReviewsRepositoryProvider
                    .overrideWithValue(const _StubReviewsRepo()),
                notificationsRepositoryProvider
                    .overrideWithValue(const _StubNotificationsRepo()),
              ],
              child: const MediScheduleApp(
                useGoogleFonts: false,
                showDebugTools: true,
              ),
            ),
          ),
        );
        await tester.pumpAndSettle();

        expect(tester.takeException(), isNull);

        final sendBtnSize = tester.getSize(
          find.byTooltip('Gửi câu hỏi tới Trợ lý AI'),
        );
        expect(sendBtnSize.height, greaterThanOrEqualTo(48));

        // Mở Tab Tài khoản -> cuộn tới nút Mở UI Kit Showcase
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
        await tester.pump();
        await tester.pump(const Duration(milliseconds: 400));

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
