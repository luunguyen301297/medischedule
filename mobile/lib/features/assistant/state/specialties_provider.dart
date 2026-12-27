import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../data/catalog_repository.dart';
import '../models/specialty_model.dart';

final specialtiesProvider = FutureProvider<List<SpecialtyModel>>(
  (ref) {
    return ref.watch(catalogRepositoryProvider).fetchSpecialties();
  },
  retry: (retryCount, error) => null,
);
