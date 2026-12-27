import 'dart:async';

import 'package:flutter_test/flutter_test.dart';
import 'package:we_secure/bridge/we_secure_api.g.dart';
import 'package:we_secure/state/we_secure_controller.dart';

import 'widget_test.dart' show FakeWeSecureBridge;

class _DelayedBridge extends FakeWeSecureBridge {
  final events = StreamController<ScanProgressEvent>.broadcast(sync: true);
  final started = Completer<void>();
  final id = Completer<String>();

  @override
  Stream<ScanProgressEvent> streamProgress() => events.stream;

  @override
  Future<String> startScan(ScanType type) {
    started.complete();
    return id.future;
  }

  void emit(String scanId, bool done) {
    events.add(
      ScanProgressEvent(
        scanId: scanId,
        step: 'audit',
        progress: done ? 1 : .3,
        currentLabel: 'Checking',
        done: done,
      ),
    );
  }
}

void main() {
  TestWidgetsFlutterBinding.ensureInitialized();

  for (final finishesEarly in [true, false]) {
    test(
      'ignore unrelated events and retain early results (early finish: $finishesEarly)',
      () async {
        final bridge = _DelayedBridge();
        final controller = WeSecureController(bridge: bridge);
        addTearDown(() async {
          controller.dispose();
          await bridge.events.close();
          bridge.dispose();
        });

        final start = controller.startScan(ScanType.quick);
        await bridge.started.future;
        bridge.emit('current', finishesEarly);
        bridge.emit('old', true);
        bridge.id.complete('current');
        await start;
        expect(controller.scanProgress?.scanId, 'current');
        expect(controller.isScanning, !finishesEarly);
        if (!finishesEarly) {
          bridge.emit('old', true);
          expect(controller.isScanning, isTrue);
          bridge.emit('current', true);
        }
        await Future<void>.delayed(Duration.zero);
        expect(controller.isScanning, isFalse);
        expect(controller.scanProgress?.done, isTrue);
      },
    );
  }
}
