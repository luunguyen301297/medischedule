import 'dart:async';
import 'dart:convert';
import 'dart:js_interop';
import 'dart:math' as math;

import 'package:web/web.dart' as web;

import '../network/api_error.dart';
import 'photo_picker_types.dart';

PhotoPickerService createPlatformPhotoPicker() =>
    const _WebCanvasPhotoPickerService();

/// Chọn ảnh trên trình duyệt và nén qua `<canvas>` về cạnh dài `<= 768px` JPEG (`~100-300 KB`)
/// khớp `shrinkPhoto` trong `web/src/features/support/AiChatWidget.tsx`.
class _WebCanvasPhotoPickerService implements PhotoPickerService {
  const _WebCanvasPhotoPickerService();

  static const int _maxOriginalBytes = 10 * 1024 * 1024;
  static const int _maxEdgePx = 768;
  static const Set<String> _allowedTypes = <String>{
    'image/jpeg',
    'image/png',
    'image/webp',
  };

  @override
  Future<PickedPhotoData?> pickSkinPhoto() async {
    final completer = Completer<PickedPhotoData?>();
    final input = web.HTMLInputElement()
      ..type = 'file'
      ..accept = 'image/jpeg,image/png,image/webp';

    var settled = false;
    void completeSafe(PickedPhotoData? val, [Object? err]) {
      if (settled) return;
      settled = true;
      input.remove();
      if (err != null) {
        completer.completeError(err);
      } else {
        completer.complete(val);
      }
    }

    input.oncancel = ((web.Event _) {
      completeSafe(null);
    }).toJS;

    input.onchange = ((web.Event _) {
      final file = input.files?.item(0);
      if (file == null) {
        completeSafe(null);
        return;
      }
      if (!_allowedTypes.contains(file.type)) {
        completeSafe(
          null,
          const MsApiError(message: 'Chỉ nhận ảnh định dạng JPG, PNG hoặc WebP.'),
        );
        return;
      }
      if (file.size > _maxOriginalBytes) {
        completeSafe(
          null,
          const MsApiError(message: 'Ảnh quá lớn (tối đa 10 MB).'),
        );
        return;
      }

      final objectUrl = web.URL.createObjectURL(file);
      final img = web.HTMLImageElement();
      img.onload = ((web.Event _) {
        try {
          web.URL.revokeObjectURL(objectUrl);
          final srcW = img.naturalWidth > 0 ? img.naturalWidth : 512;
          final srcH = img.naturalHeight > 0 ? img.naturalHeight : 512;
          final scale =
              math.min(1.0, _maxEdgePx / math.max(srcW, srcH).toDouble());
          final dstW = math.max(1, (srcW * scale).round());
          final dstH = math.max(1, (srcH * scale).round());

          final canvas = web.HTMLCanvasElement()
            ..width = dstW
            ..height = dstH;
          final ctx = canvas.getContext('2d') as web.CanvasRenderingContext2D?;
          ctx?.drawImage(img, 0, 0, dstW, dstH);

          final dataUrl = canvas.toDataURL('image/jpeg', 0.82.toJS);
          final commaIdx = dataUrl.indexOf(',');
          final rawBase64 =
              commaIdx >= 0 ? dataUrl.substring(commaIdx + 1) : dataUrl;
          final bytes = base64Decode(rawBase64);
          completeSafe(
            PickedPhotoData(
              base64Data: rawBase64,
              previewBytes: bytes,
              mimeType: 'image/jpeg',
            ),
          );
        } catch (_) {
          completeSafe(
            null,
            const MsApiError(
              message: 'Không đọc được tệp ảnh, vui lòng chọn ảnh khác.',
            ),
          );
        }
      }).toJS;

      img.onerror = ((web.Event _) {
        web.URL.revokeObjectURL(objectUrl);
        completeSafe(
          null,
          const MsApiError(
            message: 'Tệp ảnh không hợp lệ, vui lòng chọn ảnh khác.',
          ),
        );
      }).toJS;

      img.src = objectUrl;
    }).toJS;

    input.click();
    return completer.future;
  }
}

