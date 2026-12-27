import 'dart:async';
import 'dart:math' as math;

import 'package:flutter/foundation.dart';
import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';

import '../state/auth_session_notifier.dart';
import 'medi_schedule_logo.dart';

/// Đường cong chuyển động nguyên bản từ CSS mẫu: `cubic-bezier(0.22, 1, 0.36, 1)`.
const Curve _kEaseOutExpoCss = Cubic(0.22, 1.0, 0.36, 1.0);

/// Bảng màu khớp chính xác ảnh mẫu & CSS mẫu.
abstract final class _LoginColors {
  static const Color tealDark = Color(0xFF0A5263);
  static const Color tealPrimary = Color(0xFF0D6E85);
  static const Color tealHover = Color(0xFF09586B);
  static const Color tealAccent = Color(0xFF178CA4);

  static const Color headerBase = Color(0xFFC3E3E8);
  static const Color headerLightDiag = Color(0xFFE3F3F6);
  static const Color splashTop = Color(0xFFD9EEF1);
  static const Color splashBottom = Color(0xFFC2E2E7);

  static const Color textMain = Color(0xFF0F2933);
  static const Color textSub = Color(0xFF5C737D);

  static const Color inputBg = Color(0xFFF3F7F9);
  static const Color inputBorder = Color(0xFFDCE6EB);
  static const Color inputIcon = Color(0xFF6B848F);
  static const Color inputHint = Color(0xFF93A6AF);

  static const Color divider = Color(0xFFE3ECEE);
  static const Color biometricBg = Color(0xFFF1F8FA);
  static const Color error = Color(0xFFD94343);
  static const Color errorBg = Color(0xFFFFF9F9);
}

/// Màn hình Đăng nhập với 1 Master Timeline duy nhất chạy hoàn toàn trên GPU
/// (`Transform.translate` / `Transform.scale` / `Opacity` trên `RepaintBoundary` — 0 layout jank):
///
/// Timeline tổng `1600ms`:
/// - `0ms -> 480ms`: `logoPop` (`scale 0.82 -> 1.0`, `opacity 0 -> 1`)
/// - `90ms -> 560ms`: `brandName` `fadeUp` (`translateY 10 -> 0`, `opacity 0 -> 1`)
/// - `170ms -> 640ms`: `brandTagline` `fadeUp` (`translateY 10 -> 0`, `opacity 0 -> 1`)
/// - `640ms -> 780ms`: Nhịp dừng ngắn giữ khung hình Splash sắc nét ở chính giữa
/// - `780ms -> 1480ms` (`700ms cubic-bezier(0.22,1,0.36,1)`):
///     + Brand Header trượt từ chính giữa lên tâm vùng Header trên + `scale(1.0 -> 0.90)`
///     + Mảng sáng chéo góc trên-trái hiện dần, hào quang tròn giữa dịu đi
///     + Khối Form trắng có đường cong lượn sóng mềm ở đỉnh trượt từ dưới mép màn hình (`+105%`) lên `0`
/// - `1030ms -> 1600ms` (trễ đúng `250ms` sau khi Sheet bắt đầu trượt — đúng `.sheet-content` trong CSS mẫu):
///     + Nội dung bên trong Form trượt nhẹ `translateY(16 -> 0)` + `opacity(0 -> 1)` theo 3 lớp stagger mượt mà.
class LoginScreen extends ConsumerStatefulWidget {
  const LoginScreen({
    super.key,
    this.showBackButton = true,
    this.showDebugTools = false,
  });

  final bool showBackButton;
  final bool showDebugTools;

  @override
  ConsumerState<LoginScreen> createState() => _LoginScreenState();
}

class _LoginScreenState extends ConsumerState<LoginScreen>
    with TickerProviderStateMixin {
  final TextEditingController _accountController = TextEditingController();
  final TextEditingController _passwordController = TextEditingController();
  final FocusNode _accountFocus = FocusNode();
  final FocusNode _passwordFocus = FocusNode();

  late final AnimationController _masterController = AnimationController(
    vsync: this,
    duration: const Duration(milliseconds: 1600),
  );
  late final AnimationController _keyboardController = AnimationController(
    vsync: this,
    duration: const Duration(milliseconds: 360),
  );
  late final AnimationController _shakeAccountController = AnimationController(
    vsync: this,
    duration: const Duration(milliseconds: 320),
  );
  late final AnimationController _shakePasswordController = AnimationController(
    vsync: this,
    duration: const Duration(milliseconds: 320),
  );

  Timer? _startDelayTimer;
  Timer? _successResetTimer;
  bool _obscurePassword = true;
  bool _accountHasError = false;
  bool _passwordHasError = false;
  bool _loginSucceededFlash = false;
  String? _accountErrorText;
  String? _passwordErrorText;

  // Các kênh nội suy trên Master Timeline (0.0 -> 1.0 tương ứng 0 -> 1600ms)
  late final Animation<double> _logoPop = CurvedAnimation(
    parent: _masterController,
    curve: const Interval(0.0, 0.30, curve: _kEaseOutExpoCss),
  );
  late final Animation<double> _nameFadeUp = CurvedAnimation(
    parent: _masterController,
    curve: const Interval(0.06, 0.36, curve: _kEaseOutExpoCss),
  );
  late final Animation<double> _tagFadeUp = CurvedAnimation(
    parent: _masterController,
    curve: const Interval(0.11, 0.41, curve: _kEaseOutExpoCss),
  );
  // Pha trượt chính: 780ms -> 1480ms (0.4875 -> 0.925, đúng 700ms)
  late final Animation<double> _sheetTransition = CurvedAnimation(
    parent: _masterController,
    curve: const Interval(0.4875, 0.925, curve: _kEaseOutExpoCss),
  );
  // Nội dung trong sheet: trễ 250ms sau khi sheet bắt đầu trượt (1030ms -> 1600ms)
  late final Animation<double> _contentHeaderReveal = CurvedAnimation(
    parent: _masterController,
    curve: const Interval(0.64, 0.94, curve: _kEaseOutExpoCss),
  );
  late final Animation<double> _contentInputsReveal = CurvedAnimation(
    parent: _masterController,
    curve: const Interval(0.68, 0.97, curve: _kEaseOutExpoCss),
  );
  late final Animation<double> _contentActionsReveal = CurvedAnimation(
    parent: _masterController,
    curve: const Interval(0.72, 1.0, curve: _kEaseOutExpoCss),
  );
  late final Animation<double> _keyboardAnim = CurvedAnimation(
    parent: _keyboardController,
    curve: _kEaseOutExpoCss,
  );

  @override
  void initState() {
    super.initState();
    _accountFocus.addListener(_syncKeyboardFocus);
    _passwordFocus.addListener(_syncKeyboardFocus);
    // Đợi frame đầu tiên render xong mới chạy để trình duyệt không nuốt mất 200-300ms đầu của Splash
    WidgetsBinding.instance.addPostFrameCallback((_) {
      _playEntrance(initialDelayMs: 80);
    });
  }

  @override
  void dispose() {
    _startDelayTimer?.cancel();
    _successResetTimer?.cancel();
    _accountFocus.removeListener(_syncKeyboardFocus);
    _passwordFocus.removeListener(_syncKeyboardFocus);
    _accountFocus.dispose();
    _passwordFocus.dispose();
    _accountController.dispose();
    _passwordController.dispose();
    _masterController.dispose();
    _keyboardController.dispose();
    _shakeAccountController.dispose();
    _shakePasswordController.dispose();
    super.dispose();
  }

  void _syncKeyboardFocus() {
    if (!mounted) return;
    final hasFocus = _accountFocus.hasFocus || _passwordFocus.hasFocus;
    if (hasFocus) {
      _keyboardController.forward();
    } else {
      _keyboardController.reverse();
    }
  }

  /// Chạy lại toàn bộ chuỗi chuyển động từ trạng thái Splash ban đầu một cách dứt khoát, không giật lùi.
  void _playEntrance({int initialDelayMs = 40}) {
    _startDelayTimer?.cancel();
    FocusScope.of(context).unfocus();
    _masterController.value = 0.0;
    _startDelayTimer = Timer(Duration(milliseconds: initialDelayMs), () {
      if (mounted) {
        _masterController.forward(from: 0.0);
      }
    });
  }

  void _showSnack(String message) {
    ScaffoldMessenger.of(context)
      ..hideCurrentSnackBar()
      ..showSnackBar(SnackBar(content: Text(message)));
  }

  Future<void> _submit() async {
    final account = _accountController.text.trim();
    final password = _passwordController.text;

    var valid = true;
    setState(() {
      _accountHasError = false;
      _passwordHasError = false;
      _accountErrorText = null;
      _passwordErrorText = null;
    });

    if (account.isEmpty) {
      valid = false;
      _accountHasError = true;
      _accountErrorText = 'Vui lòng nhập email hoặc số điện thoại.';
      _shakeAccountController.forward(from: 0);
    }

    if (password.length < 6) {
      valid = false;
      _passwordHasError = true;
      _passwordErrorText = 'Vui lòng nhập mật khẩu (tối thiểu 6 ký tự).';
      _shakePasswordController.forward(from: 0);
    }

    if (!valid) {
      setState(() {});
      return;
    }

    final ok = await ref.read(authSessionProvider.notifier).signIn(
          login: account,
          password: password,
        );
    if (!mounted) return;
    if (ok) {
      _passwordController.clear();
      setState(() => _loginSucceededFlash = true);
      _successResetTimer?.cancel();
      _successResetTimer = Timer(const Duration(milliseconds: 900), () {
        if (!mounted) return;
        setState(() => _loginSucceededFlash = false);
        if (context.canPop()) {
          context.pop();
        } else {
          context.go('/assistant');
        }
      });
    }
  }

  @override
  Widget build(BuildContext context) {
    final session = ref.watch(authSessionProvider);
    final media = MediaQuery.of(context);
    final serverNotice = session.noticeMessage;

    if (media.viewInsets.bottom > 0 &&
        !_keyboardController.isAnimating &&
        _keyboardController.value < 1.0) {
      _keyboardController.forward();
    }

    return Scaffold(
      backgroundColor: _LoginColors.headerBase,
      resizeToAvoidBottomInset: true,
      body: LayoutBuilder(
        builder: (context, constraints) {
          final maxW = constraints.maxWidth;
          final maxH = constraints.maxHeight;
          final compact = maxH < 730;

          // Chiều cao dành cho vùng Header phía trên đường cong lượn sóng
          final headerZoneHeight = compact ? 182.0 : 238.0;
          final sheetMaxHeight =
              math.max(360.0, maxH - headerZoneHeight + 28.0);

          // Tọa độ tâm của cụm Logo khi ở Splash (giữa màn hình) vs khi ở Header
          final splashCenterY = maxH * 0.48;
          final readyCenterY = math.max(
            media.padding.top + 82.0,
            headerZoneHeight * 0.47,
          );

          return AnimatedBuilder(
            animation: Listenable.merge(<Listenable>[
              _masterController,
              _keyboardController,
            ]),
            builder: (context, _) {
              final slideT = _sheetTransition.value;
              final kbT = _keyboardAnim.value;

              // Nội suy tọa độ Y và Scale của Brand Header hoàn toàn bằng Transform (0 relayout)
              final baseCenterY =
                  splashCenterY + (readyCenterY - splashCenterY) * slideT;
              final kbShiftY = -20.0 * kbT * slideT;
              final headerOffsetY =
                  (baseCenterY + kbShiftY) - (maxH / 2);

              final readyScale = compact ? 0.86 : 0.92;
              final baseScale = 1.0 + (readyScale - 1.0) * slideT;
              final headerScale = baseScale * (1.0 - 0.12 * kbT * slideT);
              final headerOpacity = 1.0 - 0.15 * kbT * slideT;

              // Khối Form trắng trượt từ +104% chiều cao của nó lên 0
              final sheetTranslateY = (1.0 - slideT) * (sheetMaxHeight * 1.04);

              return Stack(
                fit: StackFit.expand,
                children: [
                  // 1. Nền xanh ngọc + Vầng sáng tròn Splash + Mảng sáng chéo góc trên-trái
                  RepaintBoundary(
                    child: CustomPaint(
                      size: Size(maxW, maxH),
                      painter: _HeaderBackdropPainter(
                        transitionProgress: slideT,
                      ),
                    ),
                  ),

                  // 2. Cụm Logo + MediSchedule + Tagline (chạy mượt 100% trên GPU)
                  IgnorePointer(
                    child: Center(
                      child: Transform.translate(
                        offset: Offset(0, headerOffsetY),
                        child: Transform.scale(
                          scale: headerScale,
                          child: Opacity(
                            opacity: headerOpacity,
                            child: RepaintBoundary(
                              child: _buildAnimatedBrandCluster(),
                            ),
                          ),
                        ),
                      ),
                    ),
                  ),

                  // 3. Khối Form trắng với đường cong vòm lõm mềm mại + viền sóng mờ
                  Align(
                    alignment: Alignment.bottomCenter,
                    child: Transform.translate(
                      offset: Offset(0, sheetTranslateY),
                      child: RepaintBoundary(
                        child: SizedBox(
                          width: double.infinity,
                          child: Stack(
                            clipBehavior: Clip.none,
                            children: [
                              // Lớp sóng bán trong suốt mỏng phía sau mép phải (tạo chiều sâu như ảnh mẫu)
                              Positioned(
                                top: -9,
                                left: 0,
                                right: 0,
                                height: 48,
                                child: IgnorePointer(
                                  child: CustomPaint(
                                    painter: const _TranslucentWaveRimPainter(),
                                  ),
                                ),
                              ),
                              ClipPath(
                                clipper: const _ConcaveSmileClipper(),
                                child: Container(
                                  width: double.infinity,
                                  constraints: BoxConstraints(
                                    maxHeight: sheetMaxHeight,
                                  ),
                                  color: Colors.white,
                                  child: SingleChildScrollView(
                                    padding: EdgeInsets.fromLTRB(
                                      24,
                                      compact ? 34 : 42,
                                      24,
                                      24 +
                                          math.max(
                                            0.0,
                                            media.padding.bottom * 0.5,
                                          ),
                                    ),
                                    child: _buildStaggeredFormContent(
                                      compact: compact,
                                      serverNotice: serverNotice,
                                      isSubmitting: session.isSubmitting,
                                    ),
                                  ),
                                ),
                              ),
                            ],
                          ),
                        ),
                      ),
                    ),
                  ),

                  // 4. Nút Quay lại & Replay nhỏ gọn tinh tế ở mép trên
                  Positioned(
                    top: 0,
                    left: 0,
                    right: 0,
                    child: SafeArea(
                      bottom: false,
                      child: Padding(
                        padding: const EdgeInsets.symmetric(
                          horizontal: 8,
                          vertical: 4,
                        ),
                        child: Row(
                          children: [
                            if (widget.showBackButton)
                              IconButton(
                                tooltip: 'Quay lại',
                                onPressed: () {
                                  if (context.canPop()) {
                                    context.pop();
                                  } else {
                                    context.go('/assistant');
                                  }
                                },
                                icon: Icon(
                                  Icons.arrow_back_ios_new_rounded,
                                  size: 18,
                                  color: _LoginColors.tealDark
                                      .withValues(alpha: 0.65),
                                ),
                              ),
                            const Spacer(),
                            IconButton(
                              tooltip: 'Xem lại hiệu ứng mở màn',
                              onPressed: () =>
                                  _playEntrance(initialDelayMs: 30),
                              icon: Icon(
                                Icons.replay_rounded,
                                size: 19,
                                color: _LoginColors.tealDark
                                    .withValues(alpha: 0.55),
                              ),
                            ),
                          ],
                        ),
                      ),
                    ),
                  ),
                ],
              );
            },
          );
        },
      ),
    );
  }

  Widget _buildAnimatedBrandCluster() {
    final logoT = _logoPop.value;
    final nameT = _nameFadeUp.value;
    final tagT = _tagFadeUp.value;

    return Column(
      mainAxisSize: MainAxisSize.min,
      children: [
        Opacity(
          opacity: logoT,
          child: Transform.scale(
            scale: 0.82 + 0.18 * logoT,
            child: const MediScheduleLogoMark(size: 80),
          ),
        ),
        const SizedBox(height: 6),
        Opacity(
          opacity: nameT,
          child: Transform.translate(
            offset: Offset(0, 10.0 * (1.0 - nameT)),
            child: RichText(
              text: const TextSpan(
                style: TextStyle(
                  fontSize: 29,
                  fontWeight: FontWeight.w700,
                  letterSpacing: -0.6,
                  color: _LoginColors.tealDark,
                ),
                children: <InlineSpan>[
                  TextSpan(text: 'Medi'),
                  TextSpan(
                    text: 'Schedule',
                    style: TextStyle(color: _LoginColors.tealAccent),
                  ),
                ],
              ),
            ),
          ),
        ),
        const SizedBox(height: 4),
        Opacity(
          opacity: tagT,
          child: Transform.translate(
            offset: Offset(0, 10.0 * (1.0 - tagT)),
            child: const Text(
              'Lịch khám & Hồ sơ sức khỏe',
              style: TextStyle(
                fontSize: 13.5,
                fontWeight: FontWeight.w500,
                color: _LoginColors.textSub,
              ),
            ),
          ),
        ),
      ],
    );
  }

  Widget _buildStaggeredFormContent({
    required bool compact,
    required String? serverNotice,
    required bool isSubmitting,
  }) {
    final hT = _contentHeaderReveal.value;
    final iT = _contentInputsReveal.value;
    final aT = _contentActionsReveal.value;

    return Column(
      mainAxisSize: MainAxisSize.min,
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: [
        // Lớp 1: Tiêu đề & Phụ đề
        Opacity(
          opacity: hT,
          child: Transform.translate(
            offset: Offset(0, 14.0 * (1.0 - hT)),
            child: Column(
              children: [
                const Text(
                  'Chào mừng trở lại',
                  textAlign: TextAlign.center,
                  style: TextStyle(
                    fontSize: 24,
                    fontWeight: FontWeight.w700,
                    letterSpacing: -0.3,
                    color: _LoginColors.textMain,
                  ),
                ),
                const SizedBox(height: 6),
                const Text(
                  'Đăng nhập để đặt lịch khám & xem hồ sơ',
                  textAlign: TextAlign.center,
                  style: TextStyle(
                    fontSize: 14,
                    color: _LoginColors.textSub,
                  ),
                ),
              ],
            ),
          ),
        ),
        SizedBox(height: compact ? 18 : 22),

        // Lớp 2: Thông báo lỗi server + 2 ô nhập liệu + Quên mật khẩu
        Opacity(
          opacity: iT,
          child: Transform.translate(
            offset: Offset(0, 14.0 * (1.0 - iT)),
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.stretch,
              children: [
                if (serverNotice != null && serverNotice.isNotEmpty) ...[
                  Container(
                    padding: const EdgeInsets.all(12),
                    decoration: BoxDecoration(
                      color: _LoginColors.errorBg,
                      borderRadius: BorderRadius.circular(12),
                      border: Border.all(
                        color: _LoginColors.error.withValues(alpha: 0.45),
                      ),
                    ),
                    child: Row(
                      crossAxisAlignment: CrossAxisAlignment.start,
                      children: [
                        const Icon(
                          Icons.error_outline,
                          color: _LoginColors.error,
                          size: 18,
                        ),
                        const SizedBox(width: 8),
                        Expanded(
                          child: Text(
                            serverNotice,
                            style: const TextStyle(
                              fontSize: 13,
                              color: _LoginColors.error,
                            ),
                          ),
                        ),
                      ],
                    ),
                  ),
                  const SizedBox(height: 14),
                ],

                _buildLabel('Email hoặc số điện thoại'),
                const SizedBox(height: 7),
                _ShakeWrap(
                  controller: _shakeAccountController,
                  child: _LoginInputBox(
                    controller: _accountController,
                    focusNode: _accountFocus,
                    hintText: 'Nhập email hoặc số điện thoại',
                    prefixIcon: Icons.person_outline_rounded,
                    keyboardType: TextInputType.emailAddress,
                    textInputAction: TextInputAction.next,
                    hasError: _accountHasError,
                    onSubmitted: (_) => _passwordFocus.requestFocus(),
                  ),
                ),
                AnimatedSize(
                  duration: const Duration(milliseconds: 200),
                  curve: Curves.easeOut,
                  alignment: Alignment.topLeft,
                  child: (_accountHasError && _accountErrorText != null)
                      ? Padding(
                          padding: const EdgeInsets.only(top: 6),
                          child: Text(
                            _accountErrorText!,
                            style: const TextStyle(
                              fontSize: 12.5,
                              color: _LoginColors.error,
                            ),
                          ),
                        )
                      : const SizedBox.shrink(),
                ),

                const SizedBox(height: 16),

                _buildLabel('Mật khẩu'),
                const SizedBox(height: 7),
                _ShakeWrap(
                  controller: _shakePasswordController,
                  child: _LoginInputBox(
                    controller: _passwordController,
                    focusNode: _passwordFocus,
                    hintText: 'Nhập mật khẩu',
                    prefixIcon: Icons.lock_outline_rounded,
                    obscureText: _obscurePassword,
                    textInputAction: TextInputAction.done,
                    hasError: _passwordHasError,
                    onSubmitted: (_) => _submit(),
                    suffix: IconButton(
                      tooltip:
                          _obscurePassword ? 'Hiện mật khẩu' : 'Ẩn mật khẩu',
                      icon: Icon(
                        _obscurePassword
                            ? Icons.visibility_outlined
                            : Icons.visibility_off_outlined,
                        size: 20,
                        color: _LoginColors.inputIcon,
                      ),
                      onPressed: () {
                        setState(() {
                          _obscurePassword = !_obscurePassword;
                        });
                      },
                    ),
                  ),
                ),
                AnimatedSize(
                  duration: const Duration(milliseconds: 200),
                  curve: Curves.easeOut,
                  alignment: Alignment.topLeft,
                  child: (_passwordHasError && _passwordErrorText != null)
                      ? Padding(
                          padding: const EdgeInsets.only(top: 6),
                          child: Text(
                            _passwordErrorText!,
                            style: const TextStyle(
                              fontSize: 12.5,
                              color: _LoginColors.error,
                            ),
                          ),
                        )
                      : const SizedBox.shrink(),
                ),

                Align(
                  alignment: Alignment.centerRight,
                  child: TextButton(
                    onPressed: () => _showSnack(
                      'Tính năng quên mật khẩu sẽ được nối API ở lô tiếp theo.',
                    ),
                    style: TextButton.styleFrom(
                      foregroundColor: _LoginColors.tealPrimary,
                      padding: const EdgeInsets.symmetric(
                        horizontal: 4,
                        vertical: 6,
                      ),
                    ),
                    child: const Text(
                      'Quên mật khẩu?',
                      style: TextStyle(
                        fontSize: 13.5,
                        fontWeight: FontWeight.w600,
                      ),
                    ),
                  ),
                ),
              ],
            ),
          ),
        ),

        const SizedBox(height: 4),

        // Lớp 3: Nút Đăng nhập + Divider + Google/Sinh trắc học + Đăng ký
        Opacity(
          opacity: aT,
          child: Transform.translate(
            offset: Offset(0, 14.0 * (1.0 - aT)),
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.stretch,
              children: [
                _PrimaryLoginButton(
                  label: _loginSucceededFlash
                      ? '✓ Đăng nhập thành công'
                      : 'Đăng nhập',
                  isLoading: isSubmitting,
                  onPressed: _submit,
                ),

                SizedBox(height: compact ? 16 : 20),

                const Row(
                  children: [
                    Expanded(
                      child: Divider(
                        color: _LoginColors.divider,
                        height: 1,
                      ),
                    ),
                    Flexible(
                      child: Padding(
                        padding: EdgeInsets.symmetric(horizontal: 10),
                        child: Text(
                          'Hoặc đăng nhập với',
                          maxLines: 1,
                          overflow: TextOverflow.ellipsis,
                          style: TextStyle(
                            fontSize: 13,
                            color: Color(0xFF8297A1),
                          ),
                        ),
                      ),
                    ),
                    Expanded(
                      child: Divider(
                        color: _LoginColors.divider,
                        height: 1,
                      ),
                    ),
                  ],
                ),

                SizedBox(height: compact ? 14 : 18),

                Row(
                  children: [
                    Expanded(
                      child: _PressableScaleButton(
                        pressedScale: 0.98,
                        onTap: () => _showSnack(
                          'Đăng nhập Google sẽ được kích hoạt khi cấu hình OAuth.',
                        ),
                        child: Container(
                          height: 48,
                          padding: const EdgeInsets.symmetric(horizontal: 12),
                          decoration: BoxDecoration(
                            color: Colors.white,
                            borderRadius: BorderRadius.circular(14),
                            border: Border.all(
                              color: _LoginColors.inputBorder,
                              width: 1.5,
                            ),
                          ),
                          child: const Row(
                            mainAxisAlignment: MainAxisAlignment.center,
                            children: [
                              GoogleLogoMark(size: 19),
                              SizedBox(width: 9),
                              Flexible(
                                child: Text(
                                  'Tiếp tục với Google',
                                  maxLines: 1,
                                  overflow: TextOverflow.ellipsis,
                                  style: TextStyle(
                                    fontSize: 14.5,
                                    fontWeight: FontWeight.w600,
                                    color: _LoginColors.textMain,
                                  ),
                                ),
                              ),
                            ],
                          ),
                        ),
                      ),
                    ),
                    const SizedBox(width: 12),
                    _PressableScaleButton(
                      pressedScale: 0.95,
                      onTap: () => _showSnack(
                        'Đăng nhập sinh trắc học chỉ khả dụng trên thiết bị hỗ trợ.',
                      ),
                      child: Tooltip(
                        message: 'Đăng nhập bằng vân tay / FaceID',
                        child: Container(
                          width: 52,
                          height: 48,
                          decoration: BoxDecoration(
                            color: _LoginColors.biometricBg,
                            borderRadius: BorderRadius.circular(14),
                            border: Border.all(
                              color: _LoginColors.inputBorder,
                              width: 1.5,
                            ),
                          ),
                          child: const Icon(
                            Icons.fingerprint_rounded,
                            color: _LoginColors.tealPrimary,
                            size: 24,
                          ),
                        ),
                      ),
                    ),
                  ],
                ),

                SizedBox(height: compact ? 16 : 22),

                Wrap(
                  alignment: WrapAlignment.center,
                  crossAxisAlignment: WrapCrossAlignment.center,
                  children: [
                    const Text(
                      'Chưa có tài khoản? ',
                      style: TextStyle(
                        fontSize: 14,
                        color: _LoginColors.textSub,
                      ),
                    ),
                    GestureDetector(
                      onTap: () => context.push('/register'),
                      child: const Text(
                        'Đăng ký ngay',
                        style: TextStyle(
                          fontSize: 14,
                          fontWeight: FontWeight.w600,
                          color: _LoginColors.tealPrimary,
                        ),
                      ),
                    ),
                  ],
                ),

                if (widget.showDebugTools && kDebugMode) ...[
                  const SizedBox(height: 8),
                  Center(
                    child: TextButton.icon(
                      onPressed: () => context.push('/showcase'),
                      icon: const Icon(Icons.palette_outlined, size: 16),
                      label: const Text(
                        'Mở UI Kit Showcase',
                        style: TextStyle(fontSize: 12.5),
                      ),
                      style: TextButton.styleFrom(
                        foregroundColor: _LoginColors.textSub,
                      ),
                    ),
                  ),
                ],
              ],
            ),
          ),
        ),
      ],
    );
  }

  Widget _buildLabel(String text) {
    return Text(
      text,
      style: const TextStyle(
        fontSize: 14,
        fontWeight: FontWeight.w600,
        color: _LoginColors.textMain,
      ),
    );
  }
}

/// Vẽ nền xanh ngọc, vầng sáng tròn ở trạng thái Splash và mảng sáng chéo góc trên-trái khi Form trượt lên.
class _HeaderBackdropPainter extends CustomPainter {
  const _HeaderBackdropPainter({required this.transitionProgress});

  final double transitionProgress;

  @override
  void paint(Canvas canvas, Size size) {
    final fullRect = Offset.zero & size;

    // Nền gradient xanh ngọc dịu xuyên suốt từ Splash sang Header
    canvas.drawRect(
      fullRect,
      Paint()
        ..shader = const LinearGradient(
          begin: Alignment.topCenter,
          end: Alignment.bottomCenter,
          colors: <Color>[
            _LoginColors.splashTop,
            _LoginColors.splashBottom,
          ],
        ).createShader(fullRect),
    );

    // Vầng sáng tỏa tròn ở chính giữa khi đang ở cảnh Splash (mờ dần khi chuyển cảnh)
    final glowAlpha = (1.0 - transitionProgress * 0.85).clamp(0.0, 1.0);
    if (glowAlpha > 0.01) {
      final center = Offset(size.width * 0.5, size.height * 0.47);
      final radius = size.width * 0.44;
      canvas.drawCircle(
        center,
        radius,
        Paint()
          ..shader = RadialGradient(
            colors: <Color>[
              Colors.white.withValues(alpha: 0.72 * glowAlpha),
              Colors.white.withValues(alpha: 0.25 * glowAlpha),
              Colors.white.withValues(alpha: 0.0),
            ],
            stops: const <double>[0.0, 0.52, 1.0],
          ).createShader(Rect.fromCircle(center: center, radius: radius)),
      );
    }

    // Mảng ánh sáng chéo sắc nét góc trên-trái (hiện lên mượt theo tiến độ trượt của Sheet — đúng ảnh mẫu 2)
    if (transitionProgress > 0.01) {
      final diagPath = Path()
        ..moveTo(0, 0)
        ..lineTo(size.width * 0.43, 0)
        ..lineTo(0, size.height * 0.29)
        ..close();

      canvas.drawPath(
        diagPath,
        Paint()
          ..color = _LoginColors.headerLightDiag.withValues(
            alpha: 0.78 * transitionProgress,
          ),
      );
    }
  }

  @override
  bool shouldRepaint(covariant _HeaderBackdropPainter oldDelegate) =>
      oldDelegate.transitionProgress != transitionProgress;
}

/// Đường cong vòm lõm mềm mại (concave smile) ở đỉnh phần Form trắng — khớp đúng ảnh mẫu.
class _ConcaveSmileClipper extends CustomClipper<Path> {
  const _ConcaveSmileClipper();

  @override
  Path getClip(Size size) {
    final w = size.width;
    final h = size.height;
    return Path()
      ..moveTo(0, 2)
      ..quadraticBezierTo(w * 0.48, 30, w, 6)
      ..lineTo(w, h)
      ..lineTo(0, h)
      ..close();
  }

  @override
  bool shouldReclip(covariant CustomClipper<Path> oldClipper) => false;
}

/// Lớp viền sóng bán trong suốt nhẹ ở mép trên bên phải của đường cong (tạo chiều sâu mềm mại như ảnh mẫu).
class _TranslucentWaveRimPainter extends CustomPainter {
  const _TranslucentWaveRimPainter();

  @override
  void paint(Canvas canvas, Size size) {
    final w = size.width;
    final rimPath = Path()
      ..moveTo(w * 0.36, 22)
      ..quadraticBezierTo(w * 0.74, 14, w, 4)
      ..lineTo(w, 34)
      ..lineTo(w * 0.36, 34)
      ..close();

    canvas.drawPath(
      rimPath,
      Paint()..color = Colors.white.withValues(alpha: 0.38),
    );
  }

  @override
  bool shouldRepaint(covariant CustomPainter oldDelegate) => false;
}

class _LoginInputBox extends StatefulWidget {
  const _LoginInputBox({
    required this.controller,
    required this.focusNode,
    required this.hintText,
    required this.prefixIcon,
    this.obscureText = false,
    this.hasError = false,
    this.keyboardType,
    this.textInputAction,
    this.onSubmitted,
    this.suffix,
  });

  final TextEditingController controller;
  final FocusNode focusNode;
  final String hintText;
  final IconData prefixIcon;
  final bool obscureText;
  final bool hasError;
  final TextInputType? keyboardType;
  final TextInputAction? textInputAction;
  final ValueChanged<String>? onSubmitted;
  final Widget? suffix;

  @override
  State<_LoginInputBox> createState() => _LoginInputBoxState();
}

class _LoginInputBoxState extends State<_LoginInputBox> {
  bool _focused = false;

  @override
  void initState() {
    super.initState();
    widget.focusNode.addListener(_handleFocus);
  }

  @override
  void dispose() {
    widget.focusNode.removeListener(_handleFocus);
    super.dispose();
  }

  void _handleFocus() {
    if (mounted) {
      setState(() => _focused = widget.focusNode.hasFocus);
    }
  }

  @override
  Widget build(BuildContext context) {
    final borderColor = widget.hasError
        ? _LoginColors.error
        : (_focused ? _LoginColors.tealPrimary : _LoginColors.inputBorder);
    final bgColor = widget.hasError
        ? _LoginColors.errorBg
        : (_focused ? Colors.white : _LoginColors.inputBg);
    final iconColor =
        _focused ? _LoginColors.tealPrimary : _LoginColors.inputIcon;

    return AnimatedContainer(
      duration: const Duration(milliseconds: 200),
      curve: Curves.easeOut,
      decoration: BoxDecoration(
        color: bgColor,
        borderRadius: BorderRadius.circular(14),
        border: Border.all(color: borderColor, width: 1.5),
        boxShadow: _focused && !widget.hasError
            ? <BoxShadow>[
                BoxShadow(
                  color: _LoginColors.tealPrimary.withValues(alpha: 0.12),
                  spreadRadius: 3.5,
                ),
              ]
            : const <BoxShadow>[],
      ),
      child: TextField(
        controller: widget.controller,
        focusNode: widget.focusNode,
        obscureText: widget.obscureText,
        keyboardType: widget.keyboardType,
        textInputAction: widget.textInputAction,
        onSubmitted: widget.onSubmitted,
        style: const TextStyle(
          fontSize: 15,
          color: _LoginColors.textMain,
        ),
        decoration: InputDecoration(
          border: InputBorder.none,
          enabledBorder: InputBorder.none,
          focusedBorder: InputBorder.none,
          errorBorder: InputBorder.none,
          focusedErrorBorder: InputBorder.none,
          filled: false,
          contentPadding: const EdgeInsets.symmetric(
            horizontal: 14,
            vertical: 14,
          ),
          hintText: widget.hintText,
          hintStyle: const TextStyle(
            fontSize: 15,
            color: _LoginColors.inputHint,
          ),
          prefixIcon: Icon(widget.prefixIcon, size: 19, color: iconColor),
          suffixIcon: widget.suffix,
        ),
      ),
    );
  }
}

class _PrimaryLoginButton extends StatefulWidget {
  const _PrimaryLoginButton({
    required this.label,
    required this.isLoading,
    required this.onPressed,
  });

  final String label;
  final bool isLoading;
  final VoidCallback onPressed;

  @override
  State<_PrimaryLoginButton> createState() => _PrimaryLoginButtonState();
}

class _PrimaryLoginButtonState extends State<_PrimaryLoginButton> {
  bool _pressed = false;
  bool _hovered = false;

  @override
  Widget build(BuildContext context) {
    final bgColor = (_pressed || _hovered)
        ? _LoginColors.tealHover
        : _LoginColors.tealPrimary;

    return MouseRegion(
      cursor: widget.isLoading
          ? SystemMouseCursors.basic
          : SystemMouseCursors.click,
      onEnter: (_) => setState(() => _hovered = true),
      onExit: (_) => setState(() => _hovered = false),
      child: GestureDetector(
        onTapDown:
            widget.isLoading ? null : (_) => setState(() => _pressed = true),
        onTapUp: (_) {
          if (_pressed) setState(() => _pressed = false);
          if (!widget.isLoading) widget.onPressed();
        },
        onTapCancel: () => setState(() => _pressed = false),
        child: AnimatedScale(
          scale: _pressed ? 0.97 : 1.0,
          duration: const Duration(milliseconds: 140),
          curve: Curves.easeOut,
          child: AnimatedContainer(
            duration: const Duration(milliseconds: 180),
            height: 50,
            alignment: Alignment.center,
            decoration: BoxDecoration(
              color: widget.isLoading
                  ? _LoginColors.tealPrimary.withValues(alpha: 0.9)
                  : bgColor,
              borderRadius: BorderRadius.circular(14),
              boxShadow: <BoxShadow>[
                BoxShadow(
                  color: _LoginColors.tealPrimary.withValues(alpha: 0.22),
                  blurRadius: 20,
                  offset: const Offset(0, 8),
                ),
              ],
            ),
            child: AnimatedSwitcher(
              duration: const Duration(milliseconds: 200),
              child: widget.isLoading
                  ? const SizedBox(
                      key: ValueKey<String>('spinner'),
                      width: 20,
                      height: 20,
                      child: CircularProgressIndicator(
                        strokeWidth: 2.5,
                        color: Colors.white,
                      ),
                    )
                  : Text(
                      widget.label,
                      key: ValueKey<String>(widget.label),
                      style: const TextStyle(
                        fontSize: 16,
                        fontWeight: FontWeight.w600,
                        color: Colors.white,
                      ),
                    ),
            ),
          ),
        ),
      ),
    );
  }
}

class _PressableScaleButton extends StatefulWidget {
  const _PressableScaleButton({
    required this.child,
    required this.onTap,
    this.pressedScale = 0.97,
  });

  final Widget child;
  final VoidCallback onTap;
  final double pressedScale;

  @override
  State<_PressableScaleButton> createState() => _PressableScaleButtonState();
}

class _PressableScaleButtonState extends State<_PressableScaleButton> {
  bool _pressed = false;

  @override
  Widget build(BuildContext context) {
    return MouseRegion(
      cursor: SystemMouseCursors.click,
      child: GestureDetector(
        onTapDown: (_) => setState(() => _pressed = true),
        onTapUp: (_) {
          if (_pressed) setState(() => _pressed = false);
          widget.onTap();
        },
        onTapCancel: () => setState(() => _pressed = false),
        child: AnimatedScale(
          scale: _pressed ? widget.pressedScale : 1.0,
          duration: const Duration(milliseconds: 130),
          curve: Curves.easeOut,
          child: widget.child,
        ),
      ),
    );
  }
}

/// Khớp chính xác `@keyframes shake` trong CSS mẫu: `0 -> -6px -> +6px -> -4px -> 0`.
class _ShakeWrap extends StatelessWidget {
  const _ShakeWrap({
    required this.controller,
    required this.child,
  });

  final AnimationController controller;
  final Widget child;

  static double _sampleShake(double t) {
    if (t <= 0.0 || t >= 1.0) return 0.0;
    if (t < 0.25) {
      return -6.0 * (t / 0.25);
    } else if (t < 0.50) {
      return -6.0 + 12.0 * ((t - 0.25) / 0.25);
    } else if (t < 0.75) {
      return 6.0 - 10.0 * ((t - 0.50) / 0.25);
    } else {
      return -4.0 * (1.0 - (t - 0.75) / 0.25);
    }
  }

  @override
  Widget build(BuildContext context) {
    return AnimatedBuilder(
      animation: controller,
      builder: (context, child) {
        return Transform.translate(
          offset: Offset(_sampleShake(controller.value), 0),
          child: child,
        );
      },
      child: child,
    );
  }
}
