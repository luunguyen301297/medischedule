import 'package:flutter_riverpod/flutter_riverpod.dart';

import 'photo_picker_io.dart'
    if (dart.library.js_interop) 'photo_picker_web.dart';
import 'photo_picker_types.dart';

export 'photo_picker_types.dart';

final photoPickerProvider = Provider<PhotoPickerService>((ref) {
  return createPlatformPhotoPicker();
});

