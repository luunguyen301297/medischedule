import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';

import '../../../core/theme/ms_palette.dart';
import '../../../core/theme/ms_theme.dart';
import '../../../shared/widgets/ms_widgets.dart';
import '../state/auth_session_notifier.dart';
import 'medi_schedule_logo.dart';

/// Màn hình Đăng ký tài khoản Bệnh nhân (`AC-01`, `AC-02`).
/// Giữ nguyên dữ liệu biểu mẫu và hiển thị lỗi tiếng Việt theo từng trường khi Backend trả `400`/`409`.
class RegisterScreen extends ConsumerStatefulWidget {
  const RegisterScreen({super.key});

  @override
  ConsumerState<RegisterScreen> createState() => _RegisterScreenState();
}

class _RegisterScreenState extends ConsumerState<RegisterScreen> {
  final TextEditingController _fullNameController = TextEditingController();
  final TextEditingController _emailController = TextEditingController();
  final TextEditingController _phoneController = TextEditingController();
  final TextEditingController _passwordController = TextEditingController();

  bool _obscurePassword = true;
  String? _generalError;
  Map<String, String> _fieldErrors = const <String, String>{};

  @override
  void dispose() {
    _fullNameController.dispose();
    _emailController.dispose();
    _phoneController.dispose();
    _passwordController.dispose();
    super.dispose();
  }

  Future<void> _submit() async {
    final fullName = _fullNameController.text.trim();
    final email = _emailController.text.trim();
    final phone = _phoneController.text.trim();
    final password = _passwordController.text;

    final localErrors = <String, String>{};
    if (fullName.isEmpty) {
      localErrors['fullName'] = 'Vui lòng nhập họ và tên.';
    }
    if (email.isEmpty || !email.contains('@')) {
      localErrors['email'] = 'Vui lòng nhập địa chỉ email hợp lệ.';
    }
    if (phone.length < 9) {
      localErrors['phone'] = 'Vui lòng nhập số điện thoại hợp lệ.';
    }
    if (password.length < 6) {
      localErrors['password'] = 'Mật khẩu cần tối thiểu 6 ký tự.';
    }

    if (localErrors.isNotEmpty) {
      setState(() {
        _fieldErrors = localErrors;
        _generalError = null;
      });
      return;
    }

    setState(() {
      _fieldErrors = const <String, String>{};
      _generalError = null;
    });

    final apiError =
        await ref.read(authSessionProvider.notifier).registerPatient(
              fullName: fullName,
              email: email,
              phone: phone,
              password: password,
            );

    if (!mounted) return;

    if (apiError == null) {
      ScaffoldMessenger.of(context)
        ..hideCurrentSnackBar()
        ..showSnackBar(
          const SnackBar(
            content: Text('Đăng ký tài khoản Bệnh nhân thành công.'),
          ),
        );
      if (context.canPop()) {
        context.pop();
      } else {
        context.go('/assistant');
      }
      return;
    }

    setState(() {
      _fieldErrors = apiError.fields;
      _generalError = apiError.message;
    });
  }

  @override
  Widget build(BuildContext context) {
    final session = ref.watch(authSessionProvider);
    final textTheme = Theme.of(context).textTheme;

    return Scaffold(
      appBar: AppBar(
        leading: IconButton(
          tooltip: 'Quay lại',
          constraints: const BoxConstraints(
            minWidth: MsTheme.minTouchSize,
            minHeight: MsTheme.minTouchSize,
          ),
          onPressed: () {
            if (context.canPop()) {
              context.pop();
            } else {
              context.go('/assistant');
            }
          },
          icon: const Icon(Icons.arrow_back_rounded),
        ),
        title: const Text('Đăng ký tài khoản'),
      ),
      body: SafeArea(
        child: CustomScrollView(
          slivers: [
            SliverPadding(
              padding: const EdgeInsets.all(16),
              sliver: SliverList.list(
                children: [
                  MsFlatCard(
                    backgroundColor: MsPalette.primarySoft,
                    child: Row(
                      children: [
                        const MediScheduleLogoMark(size: 46),
                        const SizedBox(width: 12),
                        Expanded(
                          child: Column(
                            crossAxisAlignment: CrossAxisAlignment.start,
                            children: [
                              Text(
                                'Tài khoản Bệnh nhân MediSchedule',
                                style: textTheme.titleMedium,
                              ),
                              const SizedBox(height: 4),
                              Text(
                                'Quản lý lịch hẹn, nhận thông báo nhắc giờ khám và lưu hồ sơ cho cả gia đình.',
                                style: textTheme.bodyMedium,
                              ),
                            ],
                          ),
                        ),
                      ],
                    ),
                  ),
                  const SizedBox(height: 16),
                  if (_generalError != null && _generalError!.isNotEmpty) ...[
                    MsFlatCard(
                      borderColor: MsPalette.error,
                      padding: const EdgeInsets.all(12),
                      child: Row(
                        crossAxisAlignment: CrossAxisAlignment.start,
                        children: [
                          const Icon(
                            Icons.error_outline,
                            color: MsPalette.error,
                            size: 20,
                          ),
                          const SizedBox(width: 8),
                          Expanded(
                            child: Text(
                              _generalError!,
                              style: textTheme.bodyMedium?.copyWith(
                                color: MsPalette.error,
                              ),
                            ),
                          ),
                        ],
                      ),
                    ),
                    const SizedBox(height: 14),
                  ],
                  MsFlatCard(
                    child: Column(
                      crossAxisAlignment: CrossAxisAlignment.stretch,
                      children: [
                        MsTextField(
                          label: 'Họ và tên *',
                          hintText: 'Ví dụ: Nguyễn Văn An',
                          controller: _fullNameController,
                          prefixIcon: Icons.badge_outlined,
                          textInputAction: TextInputAction.next,
                          errorText: _fieldErrors['fullName'],
                        ),
                        const SizedBox(height: 14),
                        MsTextField(
                          label: 'Email *',
                          hintText: 'an.nguyen@example.com',
                          controller: _emailController,
                          prefixIcon: Icons.mail_outline_rounded,
                          keyboardType: TextInputType.emailAddress,
                          textInputAction: TextInputAction.next,
                          errorText: _fieldErrors['email'],
                        ),
                        const SizedBox(height: 14),
                        MsTextField(
                          label: 'Số điện thoại *',
                          hintText: '0901234567',
                          controller: _phoneController,
                          prefixIcon: Icons.phone_outlined,
                          keyboardType: TextInputType.phone,
                          textInputAction: TextInputAction.next,
                          errorText: _fieldErrors['phone'],
                        ),
                        const SizedBox(height: 14),
                        MsTextField(
                          label: 'Mật khẩu *',
                          hintText: 'Tối thiểu 6 ký tự',
                          controller: _passwordController,
                          prefixIcon: Icons.lock_outline_rounded,
                          obscureText: _obscurePassword,
                          textInputAction: TextInputAction.done,
                          errorText: _fieldErrors['password'],
                          onSubmitted: (_) => _submit(),
                          suffixIcon: IconButton(
                            tooltip: _obscurePassword
                                ? 'Hiện mật khẩu'
                                : 'Ẩn mật khẩu',
                            onPressed: () {
                              setState(() {
                                _obscurePassword = !_obscurePassword;
                              });
                            },
                            icon: Icon(
                              _obscurePassword
                                  ? Icons.visibility_outlined
                                  : Icons.visibility_off_outlined,
                              size: 20,
                              color: MsPalette.inkSoft,
                            ),
                          ),
                        ),
                        const SizedBox(height: 20),
                        MsButton(
                          label: 'Tạo tài khoản',
                          icon: Icons.person_add_alt_1_outlined,
                          fullWidth: true,
                          isLoading: session.isSubmitting,
                          onPressed: _submit,
                        ),
                      ],
                    ),
                  ),
                  const SizedBox(height: 14),
                  Center(
                    child: TextButton(
                      onPressed: () {
                        if (context.canPop()) {
                          context.pop();
                        } else {
                          context.go('/login');
                        }
                      },
                      child: const Text('Đã có tài khoản? Quay lại Đăng nhập'),
                    ),
                  ),
                ],
              ),
            ),
          ],
        ),
      ),
    );
  }
}
