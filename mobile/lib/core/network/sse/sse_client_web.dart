import 'dart:async';
import 'dart:convert';
import 'dart:js_interop';

import 'package:dio/dio.dart';
import 'package:web/web.dart' as web;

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
  return _WebFetchSseTransport(
    baseUrl: baseUrl,
    tokenStorage: tokenStorage,
    unauthorizedSignal: unauthorizedSignal,
  );
}

/// Triển khai SSE trên trình duyệt Web bằng `fetch` + `ReadableStreamDefaultReader` + `AbortController`
/// để đọc từng chunk theo thời gian thực (`0ms` buffering) và hỗ trợ header `Authorization: Bearer <jwt>`.
class _WebFetchSseTransport implements MsSseTransport {
  const _WebFetchSseTransport({
    required this.baseUrl,
    required this.tokenStorage,
    required this.unauthorizedSignal,
  });

  final String baseUrl;
  final TokenStorage tokenStorage;
  final UnauthorizedSignal unauthorizedSignal;

  String _resolveUrl(String path) {
    final cleanBase = baseUrl.endsWith('/')
        ? baseUrl.substring(0, baseUrl.length - 1)
        : baseUrl;
    final cleanPath = path.startsWith('/') ? path : '/$path';
    return '$cleanBase$cleanPath';
  }

  @override
  Stream<MsSseEvent> connect({
    required String method,
    required String path,
    Map<String, dynamic>? body,
  }) {
    final controller = StreamController<MsSseEvent>();
    final abortController = web.AbortController();
    final byteStreamController = StreamController<List<int>>();
    var cancelled = false;

    final parsedSub = parseSseByteStream(byteStreamController.stream).listen(
      (event) {
        if (!controller.isClosed) {
          controller.add(event);
        }
      },
      onError: (Object err, StackTrace st) {
        if (!cancelled && !controller.isClosed) {
          controller.addError(err, st);
        }
      },
      onDone: () {
        if (!controller.isClosed) {
          controller.close();
        }
      },
    );

    Future<void>(() async {
      web.ReadableStreamDefaultReader? reader;
      try {
        final token = await tokenStorage.readToken();
        final headers = web.Headers()..append('Accept', 'text/event-stream');
        if (token != null && token.isNotEmpty) {
          headers.append('Authorization', 'Bearer $token');
        }
        if (body != null) {
          headers.append('Content-Type', 'application/json');
        }

        final init = body != null
            ? web.RequestInit(
                method: method,
                headers: headers,
                body: jsonEncode(body).toJS,
                signal: abortController.signal,
                cache: 'no-store',
              )
            : web.RequestInit(
                method: method,
                headers: headers,
                signal: abortController.signal,
                cache: 'no-store',
              );

        final response =
            await web.window.fetch(_resolveUrl(path).toJS, init).toDart;

        if (!response.ok) {
          final status = response.status;
          if (status == 401) {
            await tokenStorage.clearToken();
            unauthorizedSignal.notify();
          }
          String? serverMsg;
          String? serverCode;
          try {
            final errText = (await response.text().toDart).toDart;
            final decoded = jsonDecode(errText);
            if (decoded is Map) {
              serverMsg = decoded['message']?.toString();
              serverCode = decoded['code']?.toString();
            }
          } catch (_) {
            // Bỏ qua nếu body không phải JSON
          }
          if (!cancelled && !controller.isClosed) {
            controller.addError(
              MsApiError(
                message: (serverMsg != null && serverMsg.isNotEmpty)
                    ? serverMsg
                    : MsApiError.defaultNetworkMessage,
                code: serverCode,
                statusCode: status,
              ),
            );
            await byteStreamController.close();
          }
          return;
        }

        final readable = response.body;
        if (readable == null) {
          await byteStreamController.close();
          return;
        }

        reader = web.ReadableStreamDefaultReader(readable);
        while (!cancelled) {
          final result = await reader.read().toDart;
          if (result.done) {
            break;
          }
          final jsVal = result.value;
          if (jsVal != null) {
            final bytes = (jsVal as JSUint8Array).toDart;
            if (!byteStreamController.isClosed) {
              byteStreamController.add(bytes);
            }
          }
        }
        if (!byteStreamController.isClosed) {
          await byteStreamController.close();
        }
      } catch (err, st) {
        if (cancelled) return;
        if (!controller.isClosed) {
          controller.addError(
            err is MsApiError
                ? err
                : const MsApiError(message: MsApiError.defaultNetworkMessage),
            st,
          );
        }
        if (!byteStreamController.isClosed) {
          await byteStreamController.close();
        }
      } finally {
        try {
          reader?.releaseLock();
        } catch (_) {}
      }
    });

    controller.onCancel = () async {
      cancelled = true;
      try {
        abortController.abort();
      } catch (_) {}
      await parsedSub.cancel();
      if (!byteStreamController.isClosed) {
        await byteStreamController.close();
      }
    };

    return controller.stream;
  }
}
