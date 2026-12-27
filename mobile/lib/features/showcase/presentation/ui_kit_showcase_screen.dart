import 'package:flutter/material.dart';

import '../../../shared/widgets/ms_widgets.dart';

/// Màn hình trưng bày đầy đủ 8 Shared Core Widgets của MediSchedule ở mọi trạng thái (`US-06`, `AC-08`).
class UiKitShowcaseScreen extends StatefulWidget {
  const UiKitShowcaseScreen({super.key});

  @override
  State<UiKitShowcaseScreen> createState() => _UiKitShowcaseScreenState();
}

class _UiKitShowcaseScreenState extends State<UiKitShowcaseScreen> {
  bool _chipSelected = true;

  @override
  Widget build(BuildContext context) {
    return Scaffold(
      appBar: AppBar(
        title: const Text('UI Kit Showcase'),
      ),
      body: SafeArea(
        child: CustomScrollView(
          slivers: [
            SliverPadding(
              padding: const EdgeInsets.all(16),
              sliver: SliverList.list(
                children: [
                  const MsSectionHeader(
                    title: '1. Nút bấm phẳng (MsButton)',
                    subtitle: 'Chiều cao >= 48dp, không bóng đổ, đủ trạng thái',
                  ),
                  const SizedBox(height: 12),
                  Wrap(
                    spacing: 10,
                    runSpacing: 10,
                    children: [
                      MsButton(
                        label: 'Nút chính',
                        icon: Icons.check,
                        onPressed: () {},
                      ),
                      MsButton(
                        label: 'Nút phụ',
                        variant: MsButtonVariant.secondary,
                        onPressed: () {},
                      ),
                      MsButton(
                        label: 'Nút cảnh báo',
                        variant: MsButtonVariant.danger,
                        onPressed: () {},
                      ),
                      const MsButton(
                        label: 'Đang xử lý',
                        isLoading: true,
                        onPressed: null,
                      ),
                      const MsButton(
                        label: 'Đã khóa',
                        onPressed: null,
                      ),
                    ],
                  ),
                  const SizedBox(height: 24),
                  const MsSectionHeader(
                    title: '2. Nhãn trạng thái y tế (MsStatusBadge)',
                    subtitle: 'Luôn kết hợp Icon + Nhãn chữ rõ nghĩa',
                  ),
                  const SizedBox(height: 12),
                  const Wrap(
                    spacing: 8,
                    runSpacing: 8,
                    children: [
                      MsStatusBadge(
                        label: 'Đang chờ khám',
                        tone: MsStatusTone.info,
                      ),
                      MsStatusBadge(
                        label: 'Đã xác nhận',
                        tone: MsStatusTone.success,
                      ),
                      MsStatusBadge(
                        label: 'Sắp tới lượt',
                        tone: MsStatusTone.warning,
                      ),
                      MsStatusBadge(
                        label: 'Đã hủy lịch',
                        tone: MsStatusTone.error,
                      ),
                    ],
                  ),
                  const SizedBox(height: 24),
                  const MsSectionHeader(
                    title: '3. Chip chọn phẳng (MsSelectChip)',
                    subtitle: 'Dùng cho khung giờ, chuyên khoa, gợi ý AI',
                  ),
                  const SizedBox(height: 12),
                  Wrap(
                    spacing: 8,
                    runSpacing: 8,
                    children: [
                      MsSelectChip(
                        label: '08:30 - Ca sáng',
                        selected: _chipSelected,
                        onTap: () {
                          setState(() {
                            _chipSelected = !_chipSelected;
                          });
                        },
                      ),
                      MsSelectChip(
                        label: '09:00 - Ca sáng',
                        selected: !_chipSelected,
                        onTap: () {
                          setState(() {
                            _chipSelected = !_chipSelected;
                          });
                        },
                      ),
                      const MsSelectChip(
                        label: 'Đã kín lịch',
                        selected: false,
                        enabled: false,
                        onTap: null,
                      ),
                    ],
                  ),
                  const SizedBox(height: 24),
                  const MsSectionHeader(
                    title: '4. Ô nhập biểu mẫu (MsTextField)',
                    subtitle: 'Nhãn trên cố định, báo lỗi tiếng Việt rõ ràng',
                  ),
                  const SizedBox(height: 12),
                  const MsTextField(
                    label: 'Họ và tên bệnh nhân',
                    hintText: 'Ví dụ: Nguyễn Văn An',
                    prefixIcon: Icons.person_outline,
                  ),
                  const SizedBox(height: 12),
                  const MsTextField(
                    label: 'Số điện thoại liên hệ',
                    hintText: 'Nhập 10 chữ số',
                    errorText: 'Số điện thoại không đúng định dạng',
                    prefixIcon: Icons.phone_outlined,
                  ),
                  const SizedBox(height: 24),
                  const MsSectionHeader(
                    title: '5. Thẻ phẳng (MsFlatCard)',
                    subtitle: 'Phân tách hoàn toàn bằng viền #D5E7EC',
                  ),
                  const SizedBox(height: 12),
                  MsFlatCard(
                    onTap: () {},
                    child: const Text(
                      'Thẻ thông tin phòng khám phẳng có hiệu ứng chạm nhẹ và vùng chạm >= 48dp.',
                    ),
                  ),
                  const SizedBox(height: 24),
                  const MsSectionHeader(
                    title: '6. Khung xương chờ tải (MsSkeleton)',
                  ),
                  const SizedBox(height: 12),
                  const MsSkeletonList(itemCount: 2, itemHeight: 48),
                  const SizedBox(height: 24),
                  const MsSectionHeader(
                    title: '7 & 8. Khối trạng thái Rỗng & Lỗi (MsStateView)',
                  ),
                  const SizedBox(height: 12),
                  MsStateView.empty(
                    title: 'Chưa có lịch hẹn nào',
                    description:
                        'Bạn chưa đặt lịch khám nào trong tháng này.',
                    actionLabel: 'Đặt lịch ngay',
                    onAction: () {},
                  ),
                  const SizedBox(height: 12),
                  MsStateView.error(
                    description: 'Không kết nối được máy chủ',
                    onAction: () {},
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
