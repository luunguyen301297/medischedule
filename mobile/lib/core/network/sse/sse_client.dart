import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../core_providers.dart';
import 'sse_client_io.dart'
    if (dart.library.js_interop) 'sse_client_web.dart';
import 'sse_event.dart';

export 'sse_event.dart';

/// Client kết nối Server-Sent Events (SSE) dùng chung cho Trợ lý AI & Chat Nhân viên CSKH.
class MsSseClient {
  const MsSseClient(this._transport);

  final MsSseTransport _transport;

  Stream<MsSseEvent> getStream(String path) {
    return _transport.connect(method: 'GET', path: path);
  }

  Stream<MsSseEvent> postStream(String path, Map<String, dynamic> body) {
    return _transport.connect(method: 'POST', path: path, body: body);
  }
}

final sseClientProvider = Provider<MsSseClient>((ref) {
  final transport = createPlatformSseTransport(
    dio: ref.watch(dioProvider),
    baseUrl: ref.watch(apiBaseUrlProvider),
    tokenStorage: ref.watch(tokenStorageProvider),
    unauthorizedSignal: ref.watch(unauthorizedSignalProvider),
  );
  return MsSseClient(transport);
});

