import 'package:flutter/foundation.dart';

/// Đánh giá chất lượng Bác sĩ & Dịch vụ sau lượt khám (`VisitReviewDtos.VisitReview`).
@immutable
class VisitReviewModel {
  const VisitReviewModel({
    required this.appointmentId,
    required this.serviceScore,
    required this.doctorScore,
    required this.createdAt,
    this.comment,
  });

  final int appointmentId;
  final int serviceScore;
  final int doctorScore;
  final String? comment;
  final String createdAt;

  factory VisitReviewModel.fromJson(Map<String, dynamic> json) {
    return VisitReviewModel(
      appointmentId: (json['appointmentId'] as num?)?.toInt() ?? 0,
      serviceScore: (json['serviceScore'] as num?)?.toInt() ?? 5,
      doctorScore: (json['doctorScore'] as num?)?.toInt() ?? 5,
      comment: json['comment']?.toString(),
      createdAt: (json['createdAt'] ?? '').toString(),
    );
  }
}

abstract interface class VisitReviewsRepository {
  Future<List<VisitReviewModel>> fetchMyReviews();

  Future<VisitReviewModel> createReview({
    required int appointmentId,
    required int serviceScore,
    required int doctorScore,
    String? comment,
  });
}

