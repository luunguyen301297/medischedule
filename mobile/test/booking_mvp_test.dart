import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:medischedule_app/app/app.dart';
import 'package:medischedule_app/core/network/api_error.dart';
import 'package:medischedule_app/core/storage/token_storage.dart';
import 'package:medischedule_app/core/network/core_providers.dart';
import 'package:medischedule_app/core/utils/clinic_date_utils.dart';
import 'package:medischedule_app/features/account/data/profile_repository.dart';
import 'package:medischedule_app/features/account/models/patient_profile_model.dart';
import 'package:medischedule_app/features/account/presentation/profile_screen.dart';
import 'package:medischedule_app/features/appointments/data/appointments_repository.dart';
import 'package:medischedule_app/features/appointments/models/appointment_models.dart';
import 'package:medischedule_app/features/appointments/presentation/appointments_tab_screen.dart';
import 'package:medischedule_app/features/appointments/state/appointments_providers.dart';
import 'package:medischedule_app/features/assistant/data/catalog_repository.dart';
import 'package:medischedule_app/features/assistant/models/specialty_model.dart';
import 'package:medischedule_app/features/auth/data/auth_repository.dart';
import 'package:medischedule_app/features/auth/models/auth_models.dart';
import 'package:medischedule_app/features/booking/data/booking_repository.dart';
import 'package:medischedule_app/features/booking/models/booking_models.dart';
import 'package:medischedule_app/features/booking/presentation/booking_wizard_screen.dart';
import 'package:medischedule_app/features/notifications/data/notifications_repository.dart';
import 'package:medischedule_app/features/notifications/models/notification_models.dart';
import 'package:medischedule_app/shared/widgets/ms_widgets.dart';

class _FakeCatalogRepo implements CatalogRepository {
  @override
  Future<List<SpecialtyModel>> fetchSpecialties() async {
    return const <SpecialtyModel>[
      SpecialtyModel(id: 1, name: 'Cơ xương khớp'),
      SpecialtyModel(id: 2, name: 'Nội tổng quát'),
    ];
  }
}

class _FakeAuthRepo implements AuthRepository {
  bool failDuplicateEmail = false;
  UserModel currentUser = const UserModel(
    id: 101,
    email: 'lan.nguyen@example.com',
    fullName: 'Nguyễn Thị Lan',
    phone: '0908889999',
    role: 'PATIENT',
  );

  @override
  Future<UserModel> fetchMe() async => currentUser;

  @override
  Future<TokenResponseModel> login({
    required String login,
    required String password,
  }) async {
    return TokenResponseModel(
      accessToken: 'jwt-patient-101',
      mfaRequired: false,
      user: currentUser,
    );
  }

  @override
  Future<TokenResponseModel> register({
    required String fullName,
    required String email,
    required String phone,
    required String password,
  }) async {
    if (failDuplicateEmail) {
      throw const MsApiError(
        code: 'EMAIL_EXISTS',
        statusCode: 409,
        message: 'Email này đã được đăng ký trên hệ thống',
        fields: <String, String>{'email': 'Email đã được sử dụng'},
      );
    }
    currentUser = UserModel(
      id: 202,
      email: email,
      fullName: fullName,
      phone: phone,
      role: 'PATIENT',
    );
    return TokenResponseModel(
      accessToken: 'jwt-registered-202',
      mfaRequired: false,
      user: currentUser,
    );
  }
}

class _FakeProfileRepo implements ProfileRepository {
  PatientProfileModel? stored;

  @override
  Future<PatientProfileModel?> fetchMyProfile() async => stored;

  @override
  Future<PatientProfileModel> updateMyProfile(
    PatientProfileUpdateBody body,
  ) async {
    stored = PatientProfileModel(
      id: 55,
      patientCode: 'BN-00055',
      fullName: body.fullName,
      phone: body.phone,
      dateOfBirth: body.dateOfBirth,
      gender: body.gender,
      nationalId: body.nationalId,
      address: body.address,
      bhytNumber: body.bhytNumber,
      bhytValidTo: body.bhytValidTo,
      bhytRate: null, // Chờ quầy xác nhận mức hưởng
      allergyNote: body.allergyNote,
    );
    return stored!;
  }
}

class _FakeBookingRepo implements BookingRepository {
  bool failNextBookingWith409 = false;
  List<BookingDoctorModel> Function(String date, int shiftId, int? specialtyId)?
      doctorsResolver;

  @override
  Future<List<PublicDoctorModel>> fetchPublicDoctors() async {
    return const <PublicDoctorModel>[
      PublicDoctorModel(
        userId: 501,
        fullName: 'Trần Minh Hoàng',
        degree: 'TS.BS',
        specialtyName: 'Cơ xương khớp',
        licenseNo: '001234/BYT-CCHN',
        acceptsDesignation: true,
      ),
    ];
  }

  @override
  Future<List<BookingShiftModel>> fetchBookingShifts() async {
    return const <BookingShiftModel>[
      BookingShiftModel(
        id: 1,
        name: 'Sáng',
        startTime: '07:00:00',
        endTime: '11:30:00',
      ),
      BookingShiftModel(
        id: 2,
        name: 'Chiều',
        startTime: '13:00:00',
        endTime: '17:00:00',
      ),
    ];
  }

  @override
  Future<List<BookingDoctorModel>> fetchBookingDoctors({
    required String date,
    required int shiftId,
    int? specialtyId,
  }) async {
    if (doctorsResolver != null) {
      return doctorsResolver!(date, shiftId, specialtyId);
    }
    return const <BookingDoctorModel>[
      BookingDoctorModel(
        userId: 501,
        fullName: 'TS.BS Trần Minh Hoàng',
        specialtyId: 1,
        specialtyName: 'Cơ xương khớp',
      ),
    ];
  }

  @override
  Future<List<DesignationFeeModel>> fetchDesignationFees() async {
    return const <DesignationFeeModel>[
      DesignationFeeModel(specialtyId: 1, fee: 150000),
    ];
  }

  @override
  Future<BookingResultModel> createGuestBooking({
    required String date,
    required int workShiftId,
    required String fullName,
    required String phone,
    int? specialtyId,
    int? doctorUserId,
    String? symptoms,
  }) async {
    if (failNextBookingWith409) {
      throw const MsApiError(
        code: 'SHIFT_FULL',
        statusCode: 409,
        message: 'Buổi khám của bác sĩ đã kín lịch hẹn',
      );
    }
    return BookingResultModel(
      bookingCode: 'MS-261227-0001',
      visitDate: date,
      workShiftName: workShiftId == 1 ? 'Sáng' : 'Chiều',
      workShiftStart: '07:00:00',
      workShiftEnd: '11:30:00',
      startAt: '${date}T08:30:00+07:00',
      doctorName: doctorUserId != null ? 'TS.BS Trần Minh Hoàng' : null,
      specialtyName: 'Cơ xương khớp',
      patientName: fullName,
      phone: phone,
    );
  }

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
      bookingCode: 'MS-261227-0002',
      visitDate: date,
      workShiftName: workShiftId == 1 ? 'Sáng' : 'Chiều',
      workShiftStart: '07:00:00',
      workShiftEnd: '11:30:00',
      startAt: '${date}T09:00:00+07:00',
      doctorName: doctorUserId != null ? 'TS.BS Trần Minh Hoàng' : null,
      specialtyName: 'Cơ xương khớp',
      patientName: otherFullName ?? 'Nguyễn Thị Lan',
      phone: otherPhone ?? '0908889999',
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
  }) async {
    return DoctorRequestResultModel(
      id: 11,
      doctorUserId: doctorUserId,
      doctorName: 'TS.BS Trần Minh Hoàng',
      date: date,
      workShiftName: 'Sáng',
      fullName: fullName ?? 'Nguyễn Thị Lan',
      phone: phone ?? '0908889999',
      status: 'PENDING',
    );
  }
}

class _FakeAppointmentsRepo implements AppointmentsRepository {
  late List<MyAppointmentModel> items = <MyAppointmentModel>[
    MyAppointmentModel(
      id: 901,
      bookingCode: 'MS-TODAY-901',
      visitDate: ClinicDateUtils.todayIso(),
      workShiftName: 'Sáng',
      workShiftStart: '07:00:00',
      workShiftEnd: '11:30:00',
      startAt: '${ClinicDateUtils.todayIso()}T08:15:00+07:00',
      status: 'BOOKED',
      channel: 'WEB',
      designated: true,
      designationFee: 150000,
      doctorName: 'TS.BS Trần Minh Hoàng',
      specialtyName: 'Cơ xương khớp',
      roomName: 'Phòng 201',
      queueNumber: 5,
      patientName: 'Nguyễn Thị Lan',
      forSelf: true,
      personKey: 'SELF',
      hasRecord: false,
      cancellable: true,
      workShiftId: 1,
      specialtyId: 1,
      doctorUserId: 501,
      rescheduleCount: 0,
      reschedulable: true,
    ),
    const MyAppointmentModel(
      id: 902,
      bookingCode: 'MS-FAM-902',
      visitDate: '2027-01-15',
      workShiftName: 'Chiều',
      status: 'BOOKED',
      channel: 'WEB',
      designated: false,
      patientName: 'Bé Nguyễn Minh Khôi',
      forSelf: false,
      personKey: 'FAM_1',
      hasRecord: false,
      cancellable: true,
      workShiftId: 2,
      rescheduleCount: 2,
      reschedulable: false,
    ),
  ];

  @override
  Future<MyAppointmentsResponse> fetchMyAppointments() async {
    return MyAppointmentsResponse(
      cancelBeforeHours: 4,
      people: const <MyPersonModel>[
        MyPersonModel(
          key: 'SELF',
          fullName: 'Nguyễn Thị Lan',
          forSelf: true,
        ),
        MyPersonModel(
          key: 'FAM_1',
          fullName: 'Bé Nguyễn Minh Khôi',
          forSelf: false,
        ),
      ],
      items: items,
    );
  }

  @override
  Future<MyAppointmentModel> cancelAppointment({
    required int id,
    required String reason,
  }) async {
    final idx = items.indexWhere((e) => e.id == id);
    final old = items[idx];
    final updated = MyAppointmentModel(
      id: old.id,
      bookingCode: old.bookingCode,
      visitDate: old.visitDate,
      workShiftName: old.workShiftName,
      status: 'CANCELLED',
      channel: old.channel,
      designated: old.designated,
      patientName: old.patientName,
      forSelf: old.forSelf,
      personKey: old.personKey,
      hasRecord: false,
      cancellable: false,
      rescheduleCount: old.rescheduleCount,
      reschedulable: false,
      cancelReason: reason,
    );
    items = List<MyAppointmentModel>.from(items)..[idx] = updated;
    return updated;
  }

  @override
  Future<MyAppointmentModel> rescheduleAppointment({
    required int id,
    required String date,
    required int workShiftId,
    int? specialtyId,
    int? doctorUserId,
  }) async {
    final idx = items.indexWhere((e) => e.id == id);
    final old = items[idx];
    final updated = MyAppointmentModel(
      id: old.id,
      bookingCode: old.bookingCode,
      visitDate: date,
      workShiftId: workShiftId,
      workShiftName: workShiftId == 1 ? 'Sáng' : 'Chiều',
      status: 'BOOKED',
      channel: old.channel,
      designated: doctorUserId != null,
      doctorUserId: doctorUserId,
      doctorName: doctorUserId != null ? 'TS.BS Trần Minh Hoàng' : null,
      specialtyId: specialtyId,
      specialtyName: old.specialtyName,
      patientName: old.patientName,
      forSelf: old.forSelf,
      personKey: old.personKey,
      hasRecord: false,
      cancellable: true,
      rescheduleCount: old.rescheduleCount + 1,
      reschedulable: (old.rescheduleCount + 1) < 2,
    );
    items = List<MyAppointmentModel>.from(items)..[idx] = updated;
    return updated;
  }
}

class _FakeNotificationsRepo implements NotificationsRepository {
  List<NotificationItemModel> items = const <NotificationItemModel>[
    NotificationItemModel(
      id: 1,
      type: 'APPOINTMENT_REMINDER',
      content: 'Nhắc lịch hẹn khám Cơ xương khớp sáng hôm nay lúc 08:15.',
      createdAt: '2026-12-27T06:15:00+07:00',
      read: false,
    ),
    NotificationItemModel(
      id: 2,
      type: 'BOOKING_CONFIRMED',
      content: 'Đã xác nhận mã lịch MS-TODAY-901 tại Phòng 201.',
      createdAt: '2026-12-26T15:00:00+07:00',
      read: false,
    ),
  ];

  @override
  Future<int> fetchUnreadCount() async =>
      items.where((e) => !e.read).length;

  @override
  Future<List<NotificationItemModel>> fetchNotifications({
    int page = 0,
    int size = 30,
  }) async =>
      items;

  @override
  Future<void> markRead(List<int> ids) async {
    final set = ids.toSet();
    items = items
        .map((e) => set.contains(e.id) ? e.copyWith(read: true) : e)
        .toList(growable: false);
  }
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
  group('Lô 2 — Booking MVP, Appointments, QR Pass, Profile & Notifications', () {
    testWidgets(
      'AC-01, AC-02 & AC-03: Đăng ký báo lỗi trùng email giữ nguyên dữ liệu -> sửa lại đăng ký thành công & tạo Hồ sơ từ 204',
      (tester) async {
        _useViewport(tester);
        final authRepo = _FakeAuthRepo()..failDuplicateEmail = true;
        final profileRepo = _FakeProfileRepo();

        await tester.pumpWidget(
          ProviderScope(
            overrides: [
              tokenStorageProvider.overrideWithValue(InMemoryTokenStorage()),
              catalogRepositoryProvider.overrideWithValue(_FakeCatalogRepo()),
              authRepositoryProvider.overrideWithValue(authRepo),
              profileRepositoryProvider.overrideWithValue(profileRepo),
              bookingRepositoryProvider.overrideWithValue(_FakeBookingRepo()),
              appointmentsRepositoryProvider
                  .overrideWithValue(_FakeAppointmentsRepo()),
              notificationsRepositoryProvider
                  .overrideWithValue(_FakeNotificationsRepo()),
            ],
            child: const MediScheduleApp(
              useGoogleFonts: false,
              showDebugTools: false,
            ),
          ),
        );
        await tester.pumpAndSettle();

        // Sang Tab Tài khoản -> Tạo tài khoản Bệnh nhân mới
        await tester.tap(find.text('Tài khoản'));
        await tester.pumpAndSettle();
        await tester.tap(find.text('Tạo tài khoản Bệnh nhân mới'));
        await tester.pumpAndSettle();

        final fields = find.byType(TextField);
        await tester.enterText(fields.at(0), 'Lê Minh Tuấn');
        await tester.enterText(fields.at(1), 'trung@example.com');
        await tester.enterText(fields.at(2), '0912345678');
        await tester.enterText(fields.at(3), 'matkhau123');

        await tester.ensureVisible(find.text('Tạo tài khoản'));
        await tester.tap(find.text('Tạo tài khoản'));
        await tester.pumpAndSettle();

        // AC-02: Lỗi 409 hiển thị đúng field error tiếng Việt và không xóa dữ liệu đã nhập
        expect(find.text('Email đã được sử dụng'), findsOneWidget);
        expect(find.text('Lê Minh Tuấn'), findsOneWidget);

        // Sửa email -> Đăng ký thành công (AC-01)
        authRepo.failDuplicateEmail = false;
        await tester.enterText(fields.at(1), 'tuan.le@example.com');
        await tester.tap(find.text('Tạo tài khoản'));
        await tester.pumpAndSettle();

        expect(find.text('Tài khoản Bệnh nhân'), findsOneWidget);
        expect(find.text('Lê Minh Tuấn'), findsOneWidget);
        // Đợi SnackBar thông báo đăng ký tự ẩn để không che nút dưới đáy
        await tester.pump(const Duration(seconds: 5));
        await tester.pumpAndSettle();

        // AC-03: Mở Hồ sơ bệnh nhân (xử lý 204 chưa có hồ sơ -> lưu kèm thẻ BHYT chờ xác nhận)
        await tester.tap(find.text('Hồ sơ bệnh nhân của tôi'));
        await tester.pumpAndSettle();
        expect(
          find.textContaining('chưa có hồ sơ bệnh nhân tại phòng khám'),
          findsOneWidget,
        );

        final profileScroll = find
            .descendant(
              of: find.byType(ProfileScreen),
              matching: find.byWidgetPredicate(
                (w) => w is Scrollable && w.axisDirection == AxisDirection.down,
              ),
            )
            .first;

        final bhytLabel = find.text('Mã số thẻ BHYT');
        await tester.scrollUntilVisible(
          bhytLabel,
          180,
          scrollable: profileScroll,
        );
        await tester.pumpAndSettle();

        final bhytField =
            find.widgetWithText(MsTextField, 'Mã số thẻ BHYT');
        await tester.enterText(
          find.descendant(of: bhytField, matching: find.byType(TextField)),
          'DN4797912345678',
        );

        final saveBtn = find.text('Lưu hồ sơ');
        await tester.scrollUntilVisible(
          saveBtn,
          180,
          scrollable: profileScroll,
        );
        await tester.pumpAndSettle();
        await tester.tap(saveBtn);
        await tester.pumpAndSettle();

        // Cuộn ngược lên đầu trang để kiểm tra badge trạng thái BHYT chờ quầy xác nhận
        await tester.scrollUntilVisible(
          find.text('Thẻ BHYT chờ quầy xác nhận mức hưởng'),
          -220,
          scrollable: profileScroll,
        );
        await tester.pumpAndSettle();
        expect(
          find.text('Thẻ BHYT chờ quầy xác nhận mức hưởng'),
          findsOneWidget,
        );
      },
    );

    testWidgets(
      'AC-06, AC-07, AC-09, AC-14 & AC-16: Khách đặt lịch 3 bước, thấy phụ phí chỉ định, giữ form khi 409 và nhận Mã QR + Nhắc giờ hẹn khi thành công',
      (tester) async {
        _useViewport(tester);
        final bookingRepo = _FakeBookingRepo()..failNextBookingWith409 = true;
        late ProviderContainer capturedContainer;

        await tester.pumpWidget(
          ProviderScope(
            overrides: [
              tokenStorageProvider.overrideWithValue(InMemoryTokenStorage()),
              catalogRepositoryProvider.overrideWithValue(_FakeCatalogRepo()),
              bookingRepositoryProvider.overrideWithValue(bookingRepo),
            ],
            child: Consumer(
              builder: (context, ref, _) {
                capturedContainer = ProviderScope.containerOf(context);
                return const MediScheduleApp(
                  useGoogleFonts: false,
                  showDebugTools: false,
                );
              },
            ),
          ),
        );
        await tester.pumpAndSettle();

        // Từ Tab 1 AI-first bấm "Xem tất cả" -> mở bảng đầy đủ chuyên khoa -> mở Danh mục Bác sĩ & Yêu cầu đặt đích danh (AC-04, AC-05)
        await tester.tap(find.text('Xem tất cả'));
        await tester.pumpAndSettle();
        expect(find.text('Tất cả chuyên khoa (2)'), findsOneWidget);
        await tester.tap(find.text('Xem đội ngũ bác sĩ theo chuyên khoa'));
        await tester.pumpAndSettle();
        expect(find.text('TS.BS Trần Minh Hoàng'), findsOneWidget);
        expect(find.text('Nhận đặt chỉ định'), findsOneWidget);
        await tester.tap(find.text('Yêu cầu đặt đích danh'));
        await tester.pumpAndSettle();
        final reqFields = find.descendant(
          of: find.byType(BottomSheet),
          matching: find.byType(TextField),
        );
        await tester.enterText(reqFields.at(0), 'Phạm Quốc Bảo');
        await tester.enterText(reqFields.at(1), '0933445566');
        final sendReqBtn = find.text('Gửi yêu cầu xếp lịch');
        await tester.ensureVisible(sendReqBtn);
        await tester.tap(sendReqBtn);
        await tester.pumpAndSettle();
        expect(
          find.textContaining('Đã gửi yêu cầu đặt lịch với TS.BS Trần Minh Hoàng'),
          findsOneWidget,
        );
        // Đợi SnackBar thông báo gửi yêu cầu tự ẩn trước khi thao tác thanh đáy Wizard
        await tester.pump(const Duration(seconds: 5));
        await tester.pumpAndSettle();

        // Từ Danh mục Bác sĩ bấm "Đặt lịch khám" mở Wizard Đặt lịch 3 bước
        await tester.tap(find.text('Đặt lịch khám'));
        await tester.pumpAndSettle();

        final wizardScroll = find
            .descendant(
              of: find.byType(BookingWizardScreen),
              matching: find.byWidgetPredicate(
                (w) => w is Scrollable && w.axisDirection == AxisDirection.down,
              ),
            )
            .first;

        // Bước 1: Bác sĩ 501 đã được chọn sẵn từ thẻ Bác sĩ -> cuộn xuống thấy phụ phí chỉ định 150.000 đ (AC-06)
        await tester.scrollUntilVisible(
          find.textContaining('150.000 đ'),
          160,
          scrollable: wizardScroll,
        );
        await tester.pumpAndSettle();
        expect(
          find.textContaining('150.000 đ'),
          findsOneWidget,
        );

        await tester.tap(find.text('Tiếp tục'));
        await tester.pumpAndSettle();

        // Bước 2: Khách nhập Họ tên + SĐT + chọn chip triệu chứng
        final step2Fields = find.byType(TextField);
        await tester.enterText(step2Fields.at(0), 'Phạm Quốc Bảo');
        await tester.enterText(step2Fields.at(1), '0933445566');
        await tester.tap(find.text('Đau nhức xương khớp'));
        await tester.pumpAndSettle();

        await tester.tap(find.text('Tiếp tục'));
        await tester.pumpAndSettle();

        // Bước 3: Thử gửi gặp 409 SHIFT_FULL -> giữ nguyên dữ liệu (AC-09)
        expect(find.text('Phạm Quốc Bảo'), findsOneWidget);
        await tester.tap(find.text('Xác nhận đặt lịch'));
        await tester.pumpAndSettle();
        expect(
          find.text('Buổi khám của bác sĩ đã kín lịch hẹn'),
          findsOneWidget,
        );
        expect(find.text('Phạm Quốc Bảo'), findsOneWidget);

        // Có chỗ trống lại -> gửi thành công -> hiện Mã QR Phiếu hẹn & lập lịch nhắc 24h/2h (AC-07, AC-14, AC-16)
        bookingRepo.failNextBookingWith409 = false;
        await tester.tap(find.text('Xác nhận đặt lịch'));
        await tester.pumpAndSettle();

        expect(find.text('Đã giữ lịch khám thành công'), findsOneWidget);
        expect(find.text('MS-261227-0001'), findsOneWidget);
        expect(find.byType(MsQrCodeView), findsOneWidget);
        expect(
          capturedContainer
              .read(appointmentReminderProvider)
              .hasReminderFor('MS-261227-0001'),
          isTrue,
        );
      },
    );

    testWidgets(
      'AC-10..AC-13, AC-15..AC-17: Bệnh nhân thấy Chuông TB, Thẻ ngày khám, Đổi lịch khóa nút khi bác sĩ cũ không trực, Hủy lịch xóa nhắc & textScaler 1.3 không overflow',
      (tester) async {
        _useViewport(tester, size: const Size(360, 800));
        final bookingRepo = _FakeBookingRepo()
          ..doctorsResolver = (date, shiftId, specialtyId) {
            // Ở buổi Chiều (shiftId == 2), bác sĩ 501 không trực -> phải cảnh báo và khóa nút đổi lịch (AC-12)
            if (shiftId == 2) return const <BookingDoctorModel>[];
            return const <BookingDoctorModel>[
              BookingDoctorModel(
                userId: 501,
                fullName: 'TS.BS Trần Minh Hoàng',
                specialtyId: 1,
                specialtyName: 'Cơ xương khớp',
              ),
            ];
          };
        final appointmentsRepo = _FakeAppointmentsRepo();
        final notificationsRepo = _FakeNotificationsRepo();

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
                catalogRepositoryProvider.overrideWithValue(_FakeCatalogRepo()),
                authRepositoryProvider.overrideWithValue(_FakeAuthRepo()),
                bookingRepositoryProvider.overrideWithValue(bookingRepo),
                appointmentsRepositoryProvider
                    .overrideWithValue(appointmentsRepo),
                notificationsRepositoryProvider
                    .overrideWithValue(notificationsRepo),
              ],
              child: const MediScheduleApp(
                useGoogleFonts: false,
                showDebugTools: false,
              ),
            ),
          ),
        );
        await tester.pumpAndSettle();
        expect(tester.takeException(), isNull);

        // AC-15: Chuông thông báo hiện số 2 chưa đọc -> chạm vào thông báo mở chi tiết lịch khám (QrPassSheet), rồi bấm Đọc tất cả
        expect(find.byTooltip('Thông báo'), findsOneWidget);
        expect(find.text('2'), findsOneWidget);
        await tester.tap(find.byTooltip('Thông báo'));
        await tester.pumpAndSettle();
        expect(tester.takeException(), isNull);
        await tester.tap(find.textContaining('MS-TODAY-901'));
        await tester.pumpAndSettle();
        expect(find.text('Mã QR Phiếu hẹn Check-in'), findsOneWidget);
        expect(find.text('MS-TODAY-901'), findsOneWidget);
        await tester.tap(find.byTooltip('Đóng'));
        await tester.pumpAndSettle();

        expect(find.text('Đọc tất cả'), findsOneWidget);
        await tester.tap(find.text('Đọc tất cả'));
        await tester.pumpAndSettle();
        await tester.pageBack();
        await tester.pumpAndSettle();

        // AC-16 & AC-10: Mở Tab Lịch hẹn -> Thấy thẻ Hôm nay bạn có lịch khám + STT 5
        await tester.tap(find.text('Lịch hẹn'));
        await tester.pumpAndSettle();
        expect(tester.takeException(), isNull);
        expect(find.text('Hôm nay bạn có lịch khám'), findsOneWidget);
        expect(find.text('STT 5'), findsOneWidget);

        final appointmentsScroll = find
            .descendant(
              of: find.byType(AppointmentsTabScreen),
              matching: find.byWidgetPredicate(
                (w) => w is Scrollable && w.axisDirection == AxisDirection.down,
              ),
            )
            .first;

        // AC-12: Bấm Đổi lịch -> chọn buổi Chiều (bác sĩ 501 không trực) -> hiện cảnh báo và khóa nút Xác nhận đổi lịch
        final rescheduleBtn = find.text('Đổi lịch (còn 2/2)');
        await tester.scrollUntilVisible(
          rescheduleBtn,
          150,
          scrollable: appointmentsScroll,
        );
        await tester.pumpAndSettle();
        await tester.tap(rescheduleBtn);
        await tester.pumpAndSettle();
        expect(tester.takeException(), isNull);

        final sheetScroll = find
            .descendant(
              of: find.byType(BottomSheet),
              matching: find.byWidgetPredicate(
                (w) => w is Scrollable && w.axisDirection == AxisDirection.down,
              ),
            )
            .first;

        final afternoonChip = find.textContaining('Chiều (13:00');
        await tester.scrollUntilVisible(
          afternoonChip,
          140,
          scrollable: sheetScroll,
        );
        await tester.tap(afternoonChip);
        await tester.pumpAndSettle();

        await tester.scrollUntilVisible(
          find.textContaining('không trực hoặc đã kín lịch ở buổi mới'),
          140,
          scrollable: sheetScroll,
        );
        expect(
          find.textContaining('không trực hoặc đã kín lịch ở buổi mới'),
          findsOneWidget,
        );
        final confirmBtnFinder =
            find.widgetWithText(FilledButton, 'Xác nhận đổi lịch');
        await tester.scrollUntilVisible(
          confirmBtnFinder,
          140,
          scrollable: sheetScroll,
        );
        expect(
          tester.widget<FilledButton>(confirmBtnFinder).onPressed,
          isNull,
        );

        // Bệnh nhân chủ động chọn "Phòng khám sắp xếp" -> mở khóa nút và đổi lịch thành công
        final clinicArrangeChip = find.text('Phòng khám sắp xếp');
        await tester.scrollUntilVisible(
          clinicArrangeChip,
          -120,
          scrollable: sheetScroll,
        );
        await tester.tap(clinicArrangeChip);
        await tester.pumpAndSettle();
        await tester.scrollUntilVisible(
          confirmBtnFinder,
          140,
          scrollable: sheetScroll,
        );
        await tester.tap(confirmBtnFinder);
        await tester.pumpAndSettle();
        expect(tester.takeException(), isNull);
        // Đợi SnackBar thông báo đổi lịch tự ẩn trước khi mở hộp hủy lịch
        await tester.pump(const Duration(seconds: 5));
        await tester.pumpAndSettle();

        // AC-11: Đưa trang Lịch hẹn về đầu để nút Hủy lịch nằm trọn trong vùng hiển thị, sau đó tự hủy lịch
        await tester.drag(appointmentsScroll, const Offset(0, 300));
        await tester.pumpAndSettle();
        final cancelBtn = find.widgetWithText(MsButton, 'Hủy lịch').first;
        await tester.scrollUntilVisible(
          cancelBtn,
          120,
          scrollable: appointmentsScroll,
        );
        await tester.pumpAndSettle();
        await tester.tap(cancelBtn);
        await tester.pumpAndSettle();
        await tester.tap(find.text('Bận công việc đột xuất'));
        await tester.pumpAndSettle();
        await tester.tap(find.text('Xác nhận hủy lịch'));
        await tester.pumpAndSettle();
        expect(tester.takeException(), isNull);
        expect(find.textContaining('Đã hủy lịch hẹn'), findsOneWidget);
      },
    );
  });
}
