import 'package:flutter/foundation.dart';

@immutable
class PickedPhotoData {
  const PickedPhotoData({
    required this.base64Data,
    required this.previewBytes,
    required this.mimeType,
  });

  /// Chuỗi base64 thuần (KHÔNG kèm tiền tố `data:image/...;base64,`) khớp `AiChatDtos.ChatRequest.image`.
  final String base64Data;
  final Uint8List previewBytes;
  final String mimeType;
}

abstract interface class PhotoPickerService {
  /// Mở bộ chọn ảnh (`JPG`, `PNG`, `WebP` `<= 10 MB`), thu nhỏ cạnh dài `<= 768px` khi hỗ trợ.
  /// Trả về `null` nếu người dùng hủy chọn.
  Future<PickedPhotoData?> pickSkinPhoto();
}
