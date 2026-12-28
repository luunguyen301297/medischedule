import 'dart:async';
import 'dart:convert';

import 'package:flutter/foundation.dart';

/// Một sự kiện Server-Sent Events (SSE) chuẩn W3C (`event:` + `data:`).
@immutable
class MsSseEvent {
  const MsSseEvent({
    required this.event,
    required this.data,
  });

  final String event;
  final String data;
}

/// Bộ phân tách luồng byte UTF-8 thành các [MsSseEvent] an toàn:
/// sử dụng `utf8.decoder` dạng stream để không bao giờ cắt đôi ký tự tiếng Việt đa byte ở ranh giới chunk.
Stream<MsSseEvent> parseSseByteStream(Stream<List<int>> byteStream) {
  final controller = StreamController<MsSseEvent>();
  var currentEvent = 'message';
  final dataLines = <String>[];

  void flushEvent() {
    if (dataLines.isEmpty) {
      currentEvent = 'message';
      return;
    }
    final payload = dataLines.join('\n');
    dataLines.clear();
    final eventName = currentEvent;
    currentEvent = 'message';
    if (!controller.isClosed) {
      controller.add(MsSseEvent(event: eventName, data: payload));
    }
  }

  late final StreamSubscription<String> sub;
  sub = byteStream
      .transform(utf8.decoder)
      .transform(const LineSplitter())
      .listen(
    (line) {
      if (line.isEmpty) {
        flushEvent();
        return;
      }
      if (line.startsWith(':')) {
        // Dòng comment / heartbeat của SSE
        return;
      }
      final colonIdx = line.indexOf(':');
      final String field;
      String value;
      if (colonIdx < 0) {
        field = line;
        value = '';
      } else {
        field = line.substring(0, colonIdx);
        value = line.substring(colonIdx + 1);
        if (value.startsWith(' ')) {
          value = value.substring(1);
        }
      }

      if (field == 'event') {
        currentEvent = value.trim().isEmpty ? 'message' : value.trim();
      } else if (field == 'data') {
        dataLines.add(value);
      }
    },
    onError: (Object err, StackTrace st) {
      if (!controller.isClosed) {
        controller.addError(err, st);
      }
    },
    onDone: () {
      flushEvent();
      if (!controller.isClosed) {
        controller.close();
      }
    },
    cancelOnError: false,
  );

  controller.onCancel = () async {
    await sub.cancel();
  };

  return controller.stream;
}

