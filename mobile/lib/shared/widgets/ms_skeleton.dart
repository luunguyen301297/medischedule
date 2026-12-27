import 'package:flutter/material.dart';

import '../../core/theme/ms_palette.dart';
import '../../core/theme/ms_theme.dart';

/// Khối khung xương phẳng hiển thị trong lúc tải dữ liệu (không chặn màn hình bằng hộp thoại xoay).
class MsSkeleton extends StatelessWidget {
  const MsSkeleton({
    super.key,
    this.width,
    this.height = 48,
  });

  final double? width;
  final double height;

  @override
  Widget build(BuildContext context) {
    return Semantics(
      label: 'Đang tải dữ liệu',
      child: Container(
        width: width,
        height: height,
        decoration: BoxDecoration(
          color: MsPalette.skeletonBase,
          borderRadius: BorderRadius.circular(MsTheme.radiusMd),
          border: Border.all(color: MsPalette.border),
        ),
      ),
    );
  }
}

/// Danh sách khung xương phẳng gồm nhiều mục để giữ ổn định bố cục khi chờ API.
class MsSkeletonList extends StatelessWidget {
  const MsSkeletonList({
    super.key,
    this.itemCount = 4,
    this.itemHeight = 52,
  });

  final int itemCount;
  final double itemHeight;

  @override
  Widget build(BuildContext context) {
    return Column(
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: List<Widget>.generate(itemCount, (index) {
        return Padding(
          padding: EdgeInsets.only(bottom: index == itemCount - 1 ? 0 : 10),
          child: MsSkeleton(height: itemHeight),
        );
      }),
    );
  }
}
