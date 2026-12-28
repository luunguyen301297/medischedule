import 'dart:async';
import 'dart:convert';
import 'dart:typed_data';

import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:medischedule_app/app/app.dart';
import 'package:medischedule_app/core/media/photo_picker_service.dart';
import 'package:medischedule_app/core/network/api_error.dart';
import 'package:medischedule_app/core/network/core_providers.dart';
import 'package:medischedule_app/core/storage/token_storage.dart';
import 'package:medischedule_app/core/utils/clinic_date_utils.dart';
import 'package:medischedule_app/features/appointments/data/appointments_repository.dart';
import 'package:medischedule_app/features/appointments/models/appointment_models.dart';
import 'package:medischedule_app/features/assistant/data/ai_care_repository.dart';
import 'package:medischedule_app/features/assistant/models/ai_care_models.dart';
import 'package:medischedule_app/features/auth/data/auth_repository.dart';
import 'package:medischedule_app/features/auth/models/auth_models.dart';
import 'package:medischedule_app/features/booking/data/booking_repository.dart';
import 'package:medischedule_app/features/booking/models/booking_models.dart';
import 'package:medischedule_app/features/notifications/data/notifications_repository.dart';
import 'package:medischedule_app/features/notifications/models/notification_models.dart';
import 'package:medischedule_app/features/reviews/data/visit_reviews_repository.dart';
import 'package:medischedule_app/features/reviews/models/visit_review_model.dart';
import 'package:medischedule_app/features/support/data/support_repository.dart';
import 'package:medischedule_app/features/support/models/support_models.dart';

String _isoOffsetDays(int deltaDays) =>
    ClinicDateUtils.toIsoDate(
      ClinicDateUtils.nowInClinic().add(Duration(days: deltaDays)),
    );

/// Ảnh PNG 1x1 hợp lệ dùng cho kiểm thử preview ảnh vùng da gửi AI.
final Uint8List _kValidTinyPng = base64Decode(
  'iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8/x8AAwMCAO+X2ZkAAAAASUVORK5CYII=',
);

class _FakeAuthRepo implements AuthRepository {
  UserModel user = const UserModel(
    id: 58,
    email: 'benhnhan.qa@medischedule.local',
    fullName: 'Phạm Minh Khôi',
    phone: '0909888777',
    role: 'PATIENT',
  );

  @override
  Future<UserModel> fetchMe() async => user;

  @override
  Future<TokenResponseModel> login({
    required String login,
    required String password,
  }) async {
    return TokenResponseModel(
      accessToken: 'jwt-qa-58',
      mfaRequired: false,
      user: user,
    );
  }

  @override
  Future<TokenResponseModel> register({
    required String fullName,
    required String email,
    required String phone,
    required String password,
  }) async {
    return TokenResponseModel(
      accessToken: 'jwt-qa-58',
      mfaRequired: false,
      user: user,
    );
  }
}

class _ConfigurableAiCareRepo implements AiCareRepository {
  _ConfigurableAiCareRepo({
    required this.summary,
  });

  PatientCareSummaryModel summary;
  bool failWith503 = false;
  bool returnEmergency = false;
  bool? lastUsePatientContext;
  String? lastImageBase64;
  List<AiHistoryMessage> lastSentMessages = const <AiHistoryMessage>[];

  @override
  Future<PatientCareSummaryModel> fetchPatientCareSummary() async => summary;

  @override
  Future<ClinicContactInfoModel> fetchClinicContact() async {
    return const ClinicContactInfoModel(
      brandName: 'MediSchedule',
      hotline: '1900 6868',
      workingHours: 'T2 – T7: 7:00 – 20:00 · CN: 7:00 – 12:00',
      address: '125 Nguyễn Văn Linh, Quận 7, TP.HCM',
    );
  }

  @override
  Stream<AiStreamChunk> streamChat({
    required List<AiHistoryMessage> messages,
    required bool usePatientContext,
    String? imageBase64,
  }) async* {
    lastSentMessages = messages;
    lastUsePatientContext = usePatientContext;
    lastImageBase64 = imageBase64;

    if (failWith503) {
      throw const MsApiError(
        code: 'AI_UNAVAILABLE',
        statusCode: 503,
        message:
            'Trợ lý AI đang tạm bận bảo trì. Bạn có thể nhắn trực tiếp Nhân viên CSKH.',
      );
    }

    if (returnEmergency) {
      yield const AiStreamChunk.delta('Bạn có dấu hiệu đau ngực khó thở cấp.');
      yield const AiStreamChunk.done(
        AiChatReplyModel(
          reply:
              'Bạn có dấu hiệu đau ngực khó thở cấp. Vui lòng gọi 115 ngay lập tức.',
          emergency: true,
        ),
      );
      return;
    }

    final tomorrow = _isoOffsetDays(1);
    yield const AiStreamChunk.delta('Tôi đã đối chiếu đơn thuốc ');
    yield AiStreamChunk.done(
      AiChatReplyModel(
        reply:
            'Tôi đã đối chiếu đơn thuốc Paracetamol 500mg của bạn và chuẩn bị sẵn lịch tái khám Tai Mũi Họng.',
        specialty: 'Tai Mũi Họng',
        doctors: <AiSuggestedDoctorModel>[
          AiSuggestedDoctorModel(
            userId: 501,
            fullName: 'BS.CKI Lê Thanh Tùng',
            specialtyName: 'Tai Mũi Họng',
            date: tomorrow,
            workShiftId: 1,
            shiftName: 'Sáng',
            lastVisit: '2026-12-25',
          ),
        ],
        booking: AiBookingDraftModel(
          date: tomorrow,
          workShiftId: 1,
          shiftName: 'Sáng',
          startTime: '07:00:00',
          endTime: '11:30:00',
          specialtyId: 3,
          specialtyName: 'Tai Mũi Họng',
          doctorUserId: 501,
          doctorName: 'BS.CKI Lê Thanh Tùng',
          designationFee: 100000,
          note: 'Tái khám kiểm tra sau đợt điều trị Viêm họng cấp.',
        ),
      ),
    );
  }
}

class _FakePhotoPicker implements PhotoPickerService {
  @override
  Future<PickedPhotoData?> pickSkinPhoto() async {
    return PickedPhotoData(
      base64Data: base64Encode(_kValidTinyPng),
      previewBytes: _kValidTinyPng,
      mimeType: 'image/png',
    );
  }
}

class _FakeBookingRepo implements BookingRepository {
  @override
  Future<List<PublicDoctorModel>> fetchPublicDoctors() async =>
      const <PublicDoctorModel>[];

  @override
  Future<List<BookingShiftModel>> fetchBookingShifts() async =>
      const <BookingShiftModel>[];

  @override
  Future<List<BookingDoctorModel>> fetchBookingDoctors({
    required String date,
    required int shiftId,
    int? specialtyId,
  }) async =>
      const <BookingDoctorModel>[];

  @override
  Future<List<DesignationFeeModel>> fetchDesignationFees() async =>
      const <DesignationFeeModel>[];

  @override
  Future<BookingResultModel> createGuestBooking({
    required String date,
    required int workShiftId,
    required String fullName,
    required String phone,
    int? specialtyId,
    int? doctorUserId,
    String? symptoms,
  }) =>
      throw UnimplementedError();

  @override
  Future<BookingResultModel> createPatientBooking({
    required String date,
    required int workShiftId,
    int? specialtyId,
    int? doctorUserId,
    String? symptoms,
    String? otherFullName,
    String? otherPhone,
  }) async {
    return BookingResultModel(
      bookingCode: 'MS-AI-8899',
      visitDate: date,
      workShiftName: 'Sáng',
      workShiftStart: '07:00:00',
      workShiftEnd: '11:30:00',
      startAt: '${date}T08:00:00+07:00',
      doctorName: 'BS.CKI Lê Thanh Tùng',
      specialtyName: 'Tai Mũi Họng',
      patientName: 'Phạm Minh Khôi',
      phone: '0909888777',
    );
  }

  @override
  Future<DoctorRequestResultModel> createDoctorRequest({
    required bool isAuthenticatedPatient,
    required int doctorUserId,
    required String date,
    required int workShiftId,
    String? fullName,
    String? phone,
    String? symptoms,
  }) =>
      throw UnimplementedError();
}

class _LiveSupportRepo implements SupportRepository {
  final StreamController<SupportMessageModel> realtimeController =
      StreamController<SupportMessageModel>.broadcast();

  int unread = 1;
  bool markReadCalled = false;
  final List<SupportMessageModel> messages = <SupportMessageModel>[
    const SupportMessageModel(
      id: 10,
      sender: 'STAFF',
      body:
          'Chào anh Minh Khôi, sau 2 ngày dùng đơn thuốc Viêm họng cấp anh thấy đỡ đau họng chưa ạ?',
      createdAt: '2026-12-27T08:15:00+07:00',
    ),
  ];

  @override
  Future<SupportThreadModel> fetchThread({int? before}) async {
    return SupportThreadModel(
      conversation: SupportConversationInfo(
        id: 77,
        status: 'OPEN',
        customerUnread: unread,
        staffReplied: true,
      ),
      messages: List<SupportMessageModel>.unmodifiable(messages),
    );
  }

  @override
  Future<SupportMessageModel> sendMessage(String body) async {
    final msg = SupportMessageModel(
      id: messages.length + 20,
      sender: 'CUSTOMER',
      body: body,
      createdAt: '2026-12-27T08:20:00+07:00',
    );
    messages.add(msg);
    return msg;
  }

  @override
  Future<void> markRead() async {
    markReadCalled = true;
    unread = 0;
  }

  @override
  Stream<SupportMessageModel> subscribeRealtimeMessages() =>
      realtimeController.stream;
}

class _DoneAppointmentsRepo implements AppointmentsRepository {
  @override
  Future<MyAppointmentsResponse> fetchMyAppointments() async {
    final yesterday = _isoOffsetDays(-1);
    return MyAppointmentsResponse(
      cancelBeforeHours: 4,
      people: const <MyPersonModel>[
        MyPersonModel(key: 'SELF', fullName: 'Phạm Minh Khôi', forSelf: true),
      ],
      items: <MyAppointmentModel>[
        MyAppointmentModel(
          id: 701,
          bookingCode: 'MS-DONE-701',
          visitDate: yesterday,
          workShiftName: 'Sáng',
          status: 'DONE',
          channel: 'WEB',
          designated: true,
          doctorName: 'BS.CKI Lê Thanh Tùng',
          specialtyName: 'Tai Mũi Họng',
          patientId: 58,
          patientName: 'Phạm Minh Khôi',
          forSelf: true,
          personKey: 'SELF',
          hasRecord: true,
          cancellable: false,
          rescheduleCount: 0,
          reschedulable: false,
        ),
      ],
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

class _StatefulReviewsRepo implements VisitReviewsRepository {
  final List<VisitReviewModel> saved = <VisitReviewModel>[];

  @override
  Future<List<VisitReviewModel>> fetchMyReviews() async =>
      List<VisitReviewModel>.unmodifiable(saved);

  @override
  Future<VisitReviewModel> createReview({
    required int appointmentId,
    required int serviceScore,
    required int doctorScore,
    String? comment,
  }) async {
    final review = VisitReviewModel(
      appointmentId: appointmentId,
      serviceScore: serviceScore,
      doctorScore: doctorScore,
      comment: comment,
      createdAt: '2026-12-27T09:00:00+07:00',
    );
    saved.add(review);
    return review;
  }
}

class _SilentNotificationsRepo implements NotificationsRepository {
  const _SilentNotificationsRepo();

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

void _useViewport(WidgetTester tester, {Size size = const Size(390, 844)}) {
  tester.view.physicalSize = size;
  tester.view.devicePixelRatio = 1.0;
  addTearDown(() {
    tester.view.resetPhysicalSize();
    tester.view.resetDevicePixelRatio();
  });
}

void main() {
  group('Lô 3 — Login-First, AI Cá nhân hóa từ Hồ sơ & Chăm sóc Khách hàng (AC-01..AC-16)', () {
    testWidgets(
      'AC-01, AC-02 & AC-05: Mở app chưa có token vào thẳng /login -> Đăng nhập vào Home chào bệnh nhân mới -> Đăng xuất quay thẳng về /login',
      (tester) async {
        _useViewport(tester);
        final aiRepo = _ConfigurableAiCareRepo(
          summary: const PatientCareSummaryModel(), // Bệnh nhân mới chưa có bệnh án
        );
        final supportRepo = _LiveSupportRepo()..unread = 0;

        await tester.pumpWidget(
          ProviderScope(
            overrides: [
              tokenStorageProvider.overrideWithValue(InMemoryTokenStorage()),
              authRepositoryProvider.overrideWithValue(_FakeAuthRepo()),
              aiCareRepositoryProvider.overrideWithValue(aiRepo),
              supportRepositoryProvider.overrideWithValue(supportRepo),
              appointmentsRepositoryProvider
                  .overrideWithValue(_DoneAppointmentsRepo()),
              visitReviewsRepositoryProvider
                  .overrideWithValue(_StatefulReviewsRepo()),
              notificationsRepositoryProvider
                  .overrideWithValue(const _SilentNotificationsRepo()),
            ],
            child: const MediScheduleApp(useGoogleFonts: false),
          ),
        );

        await tester.pumpAndSettle();

        // AC-01: Ở màn Login, không lộ NavigationBar
        expect(find.byType(NavigationBar), findsNothing);
        expect(find.text('Chào mừng trở lại'), findsOneWidget);

        // Nhập thông tin đăng nhập PATIENT
        final loginFields = find.byType(TextField);
        await tester.enterText(
          loginFields.at(0),
          'benhnhan.qa@medischedule.local',
        );
        await tester.enterText(loginFields.at(1), 'Patient@123');
        await tester.ensureVisible(find.text('Đăng nhập'));
        await tester.pumpAndSettle();
        await tester.tap(find.text('Đăng nhập'));
        await tester.pump();
        await tester.pump(const Duration(milliseconds: 1100));
        await tester.pumpAndSettle();

        // AC-02 & AC-05: Đã vào thẳng Home AI-first với lời chào bệnh nhân mới
        expect(find.byType(NavigationBar), findsOneWidget);
        expect(
          find.text('Chào Minh Khôi, hôm nay bạn thấy thế nào?'),
          findsOneWidget,
        );
        expect(find.text('Trợ lý AI Y tế cá nhân'), findsOneWidget);
        expect(
          find.textContaining('Sẵn sàng tư vấn sức khỏe'),
          findsOneWidget,
        );

        // Bấm Đăng xuất ở Tab Tài khoản -> quay thẳng về /login
        await tester.tap(find.text('Tài khoản'));
        await tester.pumpAndSettle();
        await tester.ensureVisible(find.text('Đăng xuất'));
        await tester.pumpAndSettle();
        await tester.tap(find.text('Đăng xuất'));
        await tester.pumpAndSettle();

        expect(find.byType(NavigationBar), findsNothing);
        expect(find.text('Chào mừng trở lại'), findsOneWidget);

        await supportRepo.realtimeController.close();
      },
    );

    testWidgets(
      'AC-03, AC-04, AC-06..AC-09: Home hỏi thăm đơn thuốc đang uống -> Chat AI kèm ảnh da, chốt BookingDraft 1 chạm ra Mã QR, thu hồi quyền hồ sơ, Cảnh báo 115 & dự phòng lỗi 503',
      (tester) async {
        _useViewport(tester);
        final aiRepo = _ConfigurableAiCareRepo(
          summary: const PatientCareSummaryModel(
            latestDiagnosis: 'Viêm họng cấp',
            latestVisitDate: '2026-12-25',
            activeDrugNames: <String>['Paracetamol 500mg', 'Vitamin C 1000mg'],
          ),
        );
        final supportRepo = _LiveSupportRepo();

        await tester.pumpWidget(
          ProviderScope(
            overrides: [
              tokenStorageProvider.overrideWithValue(
                InMemoryTokenStorage('jwt-qa-58'),
              ),
              authRepositoryProvider.overrideWithValue(_FakeAuthRepo()),
              aiCareRepositoryProvider.overrideWithValue(aiRepo),
              photoPickerProvider.overrideWithValue(_FakePhotoPicker()),
              bookingRepositoryProvider.overrideWithValue(_FakeBookingRepo()),
              supportRepositoryProvider.overrideWithValue(supportRepo),
              appointmentsRepositoryProvider
                  .overrideWithValue(_DoneAppointmentsRepo()),
              visitReviewsRepositoryProvider
                  .overrideWithValue(_StatefulReviewsRepo()),
              notificationsRepositoryProvider
                  .overrideWithValue(const _SilentNotificationsRepo()),
            ],
            child: const MediScheduleApp(useGoogleFonts: false),
          ),
        );
        await tester.pumpAndSettle();

        // AC-03 & AC-04: Không còn Chuyên khoa khám, hiện đúng lời hỏi thăm sau uống thuốc
        expect(find.text('Chuyên khoa khám'), findsNothing);
        expect(find.text('Đã đồng bộ hồ sơ sức khỏe'), findsOneWidget);
        expect(
          find.textContaining('Paracetamol 500mg, Vitamin C 1000mg'),
          findsWidgets,
        );

        // Mở khung trò chuyện Trợ lý AI từ nút trên Header
        await tester.tap(find.byTooltip('Mở hội thoại Trợ lý AI'));
        await tester.pumpAndSettle();

        expect(
          find.text('Đang cá nhân hóa theo hồ sơ bệnh án của bạn'),
          findsOneWidget,
        );

        // AC-08: Đính kèm ảnh vùng da + gửi câu hỏi -> kiểm tra payload gửi usePatientContext=true & imageBase64
        await tester.tap(find.byTooltip('Đính kèm ảnh vùng da'));
        await tester.pumpAndSettle();
        expect(
          find.text('Ảnh vùng da đã sẵn sàng gửi kèm câu hỏi'),
          findsOneWidget,
        );

        await tester.enterText(
          find.byType(TextField),
          'Cổ họng tôi đỡ đau nhưng da cổ hơi ửng đỏ, nhờ đặt lịch tái khám',
        );
        await tester.tap(find.byTooltip('Gửi câu hỏi AI'));
        await tester.pumpAndSettle();

        expect(aiRepo.lastUsePatientContext, isTrue);
        expect(aiRepo.lastImageBase64, isNotNull);
        expect(find.text('BS.CKI Lê Thanh Tùng'), findsOneWidget);
        expect(find.text('Đã từng khám cho bạn'), findsOneWidget);
        expect(find.text('Phiếu đặt lịch đề xuất'), findsOneWidget);

        // AC-07: Chốt Phiếu đặt lịch đề xuất 1 chạm -> mở ngay QrPassSheet với mã MS-AI-8899
        final chatScroll = find
            .byWidgetPredicate(
              (w) => w is Scrollable && w.axisDirection == AxisDirection.down,
            )
            .last;
        await tester.scrollUntilVisible(
          find.text('Xác nhận đặt lịch ngay'),
          140,
          scrollable: chatScroll,
        );
        await tester.pumpAndSettle();
        await tester.tap(find.text('Xác nhận đặt lịch ngay'));
        await tester.pumpAndSettle();
        expect(find.text('Mã QR Phiếu hẹn Check-in'), findsOneWidget);
        expect(find.text('MS-AI-8899'), findsOneWidget);
        await tester.tap(
          find.descendant(
            of: find.byType(BottomSheet),
            matching: find.byTooltip('Đóng'),
          ),
        );
        await tester.pumpAndSettle();

        // AC-06: Bấm "Ngừng dùng hồ sơ & xóa hội thoại" -> tắt công tắc và xóa sạch tin cũ
        expect(
          find.text('Ngừng dùng hồ sơ & xóa hội thoại'),
          findsOneWidget,
        );
        await tester.tap(find.text('Ngừng dùng hồ sơ & xóa hội thoại'));
        await tester.pump();
        await tester.pumpAndSettle();
        expect(
          find.text('Chế độ hỏi chung (không đọc hồ sơ bệnh án)'),
          findsOneWidget,
        );
        expect(find.text('MS-AI-8899'), findsNothing);

        // AC-09: Cảnh báo Cấp cứu 115 khi emergency = true
        aiRepo.returnEmergency = true;
        await tester.enterText(find.byType(TextField), 'Tôi đau ngực khó thở');
        await tester.tap(find.byTooltip('Gửi câu hỏi AI'));
        await tester.pumpAndSettle();
        expect(aiRepo.lastUsePatientContext, isFalse);
        expect(
          find.textContaining('Vui lòng gọi 115'),
          findsWidgets,
        );

        // Dự phòng khi AI gặp lỗi 503 -> hiện nút "Thử gửi lại" và "Chat với Nhân viên CSKH"
        aiRepo
          ..returnEmergency = false
          ..failWith503 = true;
        await tester.enterText(find.byType(TextField), 'Cho tôi hỏi về thuốc');
        await tester.tap(find.byTooltip('Gửi câu hỏi AI'));
        await tester.pumpAndSettle();
        expect(find.text('Thử gửi lại'), findsOneWidget);
        expect(find.text('Chat với Nhân viên CSKH'), findsOneWidget);

        await supportRepo.realtimeController.close();
      },
    );

    testWidgets(
      'AC-10..AC-16: Badge tin chưa đọc CSKH, Chat thời gian thực qua SSE, Đánh giá lượt khám <= 3 sao mời kết nối CSKH, Hotline 1900 6868 & textScaler 1.3 không overflow',
      (tester) async {
        _useViewport(tester, size: const Size(360, 800));
        final aiRepo = _ConfigurableAiCareRepo(
          summary: const PatientCareSummaryModel(
            latestDiagnosis: 'Viêm họng cấp',
            activeDrugNames: <String>['Paracetamol 500mg'],
          ),
        );
        final supportRepo = _LiveSupportRepo();
        final reviewsRepo = _StatefulReviewsRepo();

        await tester.pumpWidget(
          MediaQuery(
            data: const MediaQueryData(
              size: Size(360, 800),
              textScaler: TextScaler.linear(1.3),
            ),
            child: ProviderScope(
              overrides: [
                tokenStorageProvider.overrideWithValue(
                  InMemoryTokenStorage('jwt-qa-58'),
                ),
                authRepositoryProvider.overrideWithValue(_FakeAuthRepo()),
                aiCareRepositoryProvider.overrideWithValue(aiRepo),
                supportRepositoryProvider.overrideWithValue(supportRepo),
                appointmentsRepositoryProvider
                    .overrideWithValue(_DoneAppointmentsRepo()),
                visitReviewsRepositoryProvider.overrideWithValue(reviewsRepo),
                notificationsRepositoryProvider
                    .overrideWithValue(const _SilentNotificationsRepo()),
              ],
              child: const MediScheduleApp(useGoogleFonts: false),
            ),
          ),
        );
        await tester.pumpAndSettle();
        expect(tester.takeException(), isNull);

        // AC-11 & AC-14: Kiểm tra thanh CSKH có badge "1 tin phản hồi mới" và Tổng đài 1900 6868
        expect(find.text('1 tin phản hồi mới'), findsOneWidget);
        expect(find.textContaining('Tổng đài 1900 6868'), findsOneWidget);
        expect(tester.takeException(), isNull);

        // AC-10 & AC-11: Mở Chat CSKH qua nút "Chat CSKH" -> tự động markRead + gửi tin + nhận tin nhân viên trực tiếp qua SSE
        await tester.tap(find.text('Chat CSKH'));
        await tester.pumpAndSettle();
        expect(tester.takeException(), isNull);
        expect(supportRepo.markReadCalled, isTrue);
        expect(
          find.textContaining('sau 2 ngày dùng đơn thuốc Viêm họng cấp'),
          findsOneWidget,
        );

        await tester.enterText(
          find.byType(TextField),
          'Em đã đỡ đau họng nhiều rồi, cảm ơn phòng khám!',
        );
        await tester.tap(find.byTooltip('Gửi tin nhắn CSKH'));
        await tester.pumpAndSettle();
        expect(
          find.text('Em đã đỡ đau họng nhiều rồi, cảm ơn phòng khám!'),
          findsOneWidget,
        );

        // Giả lập Nhân viên CSKH gửi tin nhắn mới qua luồng SSE realtime
        supportRepo.realtimeController.add(
          const SupportMessageModel(
            id: 99,
            sender: 'STAFF',
            body: 'Dạ anh nhớ uống đủ liệu trình 5 ngày nhé ạ!',
            createdAt: '2026-12-27T08:22:00+07:00',
          ),
        );
        await tester.pumpAndSettle();
        expect(
          find.text('Dạ anh nhớ uống đủ liệu trình 5 ngày nhé ạ!'),
          findsOneWidget,
        );
        expect(tester.takeException(), isNull);

        await tester.tap(find.byTooltip('Quay lại'));
        await tester.pumpAndSettle();

        // AC-12 & AC-13: Chạm pill Đánh giá chất lượng khám trên Home -> chấm 2 sao dịch vụ -> hiện hộp cầu thị mời kết nối CSKH
        final reviewPill = find.textContaining('Đánh giá chất lượng khám');
        await tester.ensureVisible(reviewPill);
        await tester.pumpAndSettle();
        await tester.tap(reviewPill);
        await tester.pumpAndSettle();
        expect(tester.takeException(), isNull);

        await tester.tap(find.byTooltip('Điểm dịch vụ: 2 sao'));
        await tester.pumpAndSettle();
        expect(find.text('Chưa hài lòng'), findsOneWidget);

        final submitReviewBtn = find.text('Gửi đánh giá');
        await tester.ensureVisible(submitReviewBtn);
        await tester.tap(submitReviewBtn);
        await tester.pumpAndSettle();
        expect(tester.takeException(), isNull);

        expect(reviewsRepo.saved.length, 1);
        expect(reviewsRepo.saved.first.serviceScore, 2);
        expect(
          find.text('Cảm ơn bạn đã phản hồi thẳng thắn'),
          findsOneWidget,
        );
        expect(
          find.text('Nhắn tin trực tiếp với Nhân viên CSKH'),
          findsOneWidget,
        );

        // Chạm nút chuyển thẳng sang khung Chat CSKH với nội dung nháp điền sẵn mã lượt khám
        await tester.tap(find.text('Nhắn tin trực tiếp với Nhân viên CSKH'));
        await tester.pumpAndSettle();
        expect(find.text('Chăm sóc khách hàng'), findsOneWidget);
        expect(
          find.textContaining('MS-DONE-701'),
          findsOneWidget,
        );
        expect(tester.takeException(), isNull);

        await supportRepo.realtimeController.close();
      },
    );
  });
}
