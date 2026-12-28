import 'photo_picker_types.dart';

PhotoPickerService createPlatformPhotoPicker() => const _IoPhotoPickerService();

class _IoPhotoPickerService implements PhotoPickerService {
  const _IoPhotoPickerService();

  @override
  Future<PickedPhotoData?> pickSkinPhoto() async {
    return null;
  }
}

