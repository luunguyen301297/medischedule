import 'dart:async';
import 'dart:convert';
import 'dart:typed_data';

import 'package:dio/dio.dart';

import '../../storage/token_storage.dart';
import '../api_error.dart';
import '../core_providers.dart';
import 'sse_event.dart';

abstract interface class MsSseTransport {
  Stream<MsSseEvent> connect({
    required String method,
    required String path,
    Map<String, dynamic>? body,
  });
}

MsSseTransport createPlatformSseTransport({
  required Dio dio,
  required String baseUrl,
  required TokenStorage tokenStorage,
  required UnauthorizedSignal unauthorizedSignal,
}) {
  return _IoDioSseTransport(dio);
}

class _IoDioSseTransport implements MsSseTransport {
  const _IoDioSseTransport(this._dio);

  final Dio _dio;

  @override
  Stream<MsSseEvent> connect({
    required String method,
    required String path,
    Map<String, dynamic>? body,
  }) {
    final controller = StreamController<MsSseEvent>();
    final cancelToken = CancelToken();
    StreamSubscription<MsSseEvent>? sseSub;

    Future<void>(() async {
      try {
        final response = await _dio.request<ResponseBody>(
          path,
          data: body != null ? jsonEncode(body) : null,
          cancelToken: cancelToken,
          options: Options(
            method: method,
            responseType: ResponseType.stream,
            headers: <String, dynamic>{
              'Accept': 'text/event-stream',
              if (body != null) 'Content-Type': 'application/json',
            },
          ),
        );

        final responseBody = response.data;
        if (responseBody == null) {
          await controller.close();
          return;
        }

        sseSub = parseSseByteStream(
          responseBody.stream.map<List<int>>((Uint8List c) => c),
        ).listen(
          (event) {
            if (!controller.isClosed) {
              controller.add(event);
            }
          },
          onError: (Object err, StackTrace st) {
            if (!cancelToken.isCancelled && !controller.isClosed) {
              controller.addError(MsApiError.from(err), st);
            }
          },
          onDone: () {
            if (!controller.isClosed) {
              controller.close();
            }
          },
        );
      } catch (err, st) {
        if (cancelToken.isCancelled || controller.isClosed) return;
        // Nếu Dio trả lỗi kèm ResponseBody dạng stream, đọc JSON lỗi tiếng Việt bên trong
        if (err is DioException && err.response?.data is ResponseBody) {
          try {
            final rb = err.response!.data as ResponseBody;
            final bytes = await rb.stream
                .fold<List<int>>(<int>[], (acc, chunk) => acc..addAll(chunk));
            final decoded = jsonDecode(utf8.decode(bytes));
            if (decoded is Map) {
              final msg = decoded['message']?.toString();
              final code = decoded['code']?.toString();
              if (msg != null && msg.isNotEmpty) {
                controller.addError(
                  MsApiError(
                    message: msg,
                    code: code,
                    statusCode: err.response?.statusCode,
                  ),
                  st,
                );
                await controller.close();
                return;
              }
            }
          } catch (_) {
            // Fallback xuống MsApiError.from(err)
          }
        }
        controller.addError(MsApiError.from(err), st);
        await controller.close();
      }
    });

    controller.onCancel = () async {
      if (!cancelToken.isCancelled) {
        cancelToken.cancel('SSE stream disposed');
      }
      await sseSub?.cancel();
    };

    return controller.stream;
  }
}
