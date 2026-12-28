import 'dart:convert';

import 'package:dio/dio.dart';
import 'package:flutter/foundation.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../../core/network/api_error.dart';
import '../../../core/network/core_providers.dart';
import '../../../core/network/sse/sse_client.dart';
import '../models/ai_care_models.dart';

@immutable
class AiStreamChunk {
  const AiStreamChunk.delta(this.deltaText) : finalReply = null;
  const AiStreamChunk.done(this.finalReply) : deltaText = null;

  final String? deltaText;
  final AiChatReplyModel? finalReply;
}

abstract interface class AiCareRepository {
  Future<PatientCareSummaryModel> fetchPatientCareSummary();

  Future<ClinicContactInfoModel> fetchClinicContact();

  Stream<AiStreamChunk> streamChat({
    required List<AiHistoryMessage> messages,
    required bool usePatientContext,
    String? imageBase64,
  });
}

class DioAiCareRepository implements AiCareRepository {
  const DioAiCareRepository(this._dio, this._sseClient);

  final Dio _dio;
  final MsSseClient _sseClient;

  @override
  Future<PatientCareSummaryModel> fetchPatientCareSummary() async {
    String? latestDiagnosis;
    String? latestVisitDate;
    String? latestDoctorName;
    String? followUpDate;
    String? abnormalLabName;
    String? abnormalLabFlag;
    final drugNames = <String>[];

    // 1. Tải tóm tắt bệnh án đã ký
    try {
      final summaryRes =
          await _dio.get<Map<String, dynamic>>('/patient/records/summary');
      final data = summaryRes.data ?? const <String, dynamic>{};

      final diagnoses = data['diagnoses'];
      if (diagnoses is List && diagnoses.isNotEmpty) {
        final first = diagnoses.first;
        if (first is Map) {
          latestDiagnosis = first['diagnosis']?.toString();
          latestVisitDate = first['visitDate']?.toString();
          latestDoctorName = first['doctorName']?.toString();
          followUpDate = first['followUpDate']?.toString();
        }
      }

      final medications = data['medications'];
      if (medications is List) {
        for (final item in medications.take(3)) {
          if (item is Map && item['line'] is Map) {
            final drug = (item['line'] as Map)['drugName']?.toString().trim();
            if (drug != null &&
                drug.isNotEmpty &&
                !drugNames.contains(drug)) {
              drugNames.add(drug);
            }
          }
        }
      }

      final labs = data['labs'];
      if (labs is List) {
        for (final item in labs.reversed) {
          if (item is Map && item['value'] is Map) {
            final flag = (item['value'] as Map)['flag']?.toString();
            if (flag == 'HIGH' || flag == 'LOW') {
              abnormalLabName = item['serviceName']?.toString();
              abnormalLabFlag = flag;
              break;
            }
          }
        }
      }
    } catch (_) {
      // Tài khoản chưa có hồ sơ hoặc mạng tạm chậm -> trả về mặc định an toàn
    }

    // 2. Ưu tiên lấy thuốc đang còn trong liệu trình uống từ /patient/medication-reminders
    try {
      final remRes =
          await _dio.get<List<dynamic>>('/patient/medication-reminders');
      final list = remRes.data ?? const <dynamic>[];
      final activeFromReminders = <String>[];
      for (final r in list) {
        if (r is Map) {
          final name = r['drugName']?.toString().trim();
          if (name != null &&
              name.isNotEmpty &&
              !activeFromReminders.contains(name)) {
            activeFromReminders.add(name);
          }
        }
      }
      if (activeFromReminders.isNotEmpty) {
        drugNames
          ..clear()
          ..addAll(activeFromReminders.take(3));
      }
    } catch (_) {}

    return PatientCareSummaryModel(
      latestDiagnosis: latestDiagnosis,
      latestVisitDate: latestVisitDate,
      latestDoctorName: latestDoctorName,
      followUpDate: followUpDate,
      activeDrugNames: List<String>.unmodifiable(drugNames),
      abnormalLabName: abnormalLabName,
      abnormalLabFlag: abnormalLabFlag,
    );
  }

  @override
  Future<ClinicContactInfoModel> fetchClinicContact() async {
    try {
      final res = await _dio
          .get<Map<String, dynamic>>('/public/site-content/homepage');
      return ClinicContactInfoModel.fromHomepageJson(
        res.data ?? const <String, dynamic>{},
      );
    } catch (_) {
      return ClinicContactInfoModel.fallback;
    }
  }

  @override
  Stream<AiStreamChunk> streamChat({
    required List<AiHistoryMessage> messages,
    required bool usePatientContext,
    String? imageBase64,
  }) async* {
    final historyWindow = messages.length > 10
        ? messages.sublist(messages.length - 10)
        : messages;

    final body = <String, dynamic>{
      'messages': historyWindow.map((m) => m.toJson()).toList(growable: false),
      'usePatientContext': usePatientContext,
      if (imageBase64 != null && imageBase64.isNotEmpty) 'image': imageBase64,
    };

    await for (final event
        in _sseClient.postStream('/public/ai/chat/stream', body)) {
      if (event.data.trim().isEmpty) continue;
      final decoded = jsonDecode(event.data);
      if (decoded is! Map) continue;
      final map = Map<String, dynamic>.from(decoded);

      if (event.event == 'delta') {
        final text = map['text']?.toString() ?? '';
        if (text.isNotEmpty) {
          yield AiStreamChunk.delta(text);
        }
      } else if (event.event == 'done') {
        yield AiStreamChunk.done(AiChatReplyModel.fromJson(map));
      } else if (event.event == 'error') {
        throw MsApiError(
          message: map['message']?.toString() ??
              'Trợ lý AI đang tạm bận, vui lòng thử lại hoặc nhắn tin cho Nhân viên CSKH.',
          code: map['code']?.toString(),
        );
      }
    }
  }
}

final aiCareRepositoryProvider = Provider<AiCareRepository>((ref) {
  return DioAiCareRepository(
    ref.watch(dioProvider),
    ref.watch(sseClientProvider),
  );
});

