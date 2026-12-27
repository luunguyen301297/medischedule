import 'package:dio/dio.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../../core/network/core_providers.dart';
import '../models/specialty_model.dart';

abstract interface class CatalogRepository {
  Future<List<SpecialtyModel>> fetchSpecialties();
}

class DioCatalogRepository implements CatalogRepository {
  const DioCatalogRepository(this._dio);

  final Dio _dio;

  @override
  Future<List<SpecialtyModel>> fetchSpecialties() async {
    final response = await _dio.get<List<dynamic>>('/public/specialties');
    final rawList = response.data ?? const <dynamic>[];
    return rawList
        .whereType<Map>()
        .map((item) => SpecialtyModel.fromJson(Map<String, dynamic>.from(item)))
        .toList(growable: false);
  }
}

final catalogRepositoryProvider = Provider<CatalogRepository>((ref) {
  return DioCatalogRepository(ref.watch(dioProvider));
});
