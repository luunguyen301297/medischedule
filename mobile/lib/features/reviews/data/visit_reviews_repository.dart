import 'package:dio/dio.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../../core/network/core_providers.dart';
import '../models/visit_review_model.dart';

class DioVisitReviewsRepository implements VisitReviewsRepository {
  const DioVisitReviewsRepository(this._dio);

  final Dio _dio;

  @override
  Future<List<VisitReviewModel>> fetchMyReviews() async {
    final res = await _dio.get<List<dynamic>>('/patient/visit-reviews');
    final list = res.data ?? const <dynamic>[];
    return list
        .whereType<Map>()
        .map((e) => VisitReviewModel.fromJson(Map<String, dynamic>.from(e)))
        .toList(growable: false);
  }

  @override
  Future<VisitReviewModel> createReview({
    required int appointmentId,
    required int serviceScore,
    required int doctorScore,
    String? comment,
  }) async {
    final cleanComment = comment?.trim();
    final res = await _dio.post<Map<String, dynamic>>(
      '/patient/visit-reviews',
      data: <String, dynamic>{
        'appointmentId': appointmentId,
        'serviceScore': serviceScore,
        'doctorScore': doctorScore,
        if (cleanComment != null && cleanComment.isNotEmpty)
          'comment': cleanComment,
      },
    );
    return VisitReviewModel.fromJson(res.data ?? const {});
  }
}

final visitReviewsRepositoryProvider = Provider<VisitReviewsRepository>((ref) {
  return DioVisitReviewsRepository(ref.watch(dioProvider));
});

