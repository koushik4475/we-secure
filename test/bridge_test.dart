import 'dart:async';

import 'package:flutter/services.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:we_secure/bridge/we_secure_api.g.dart';
import 'package:we_secure/state/we_secure_controller.dart';

void main() {
  TestWidgetsFlutterBinding.ensureInitialized();

  const startScanChannel =
      'dev.flutter.pigeon.we_secure.WeSecureHostApi.startScan';
  const getLatestCompletedChannel =
      'dev.flutter.pigeon.we_secure.WeSecureHostApi.getLatestCompletedScan';
  const streamProgressChannel =
      'dev.flutter.pigeon.we_secure.WeSecureScanEvents.streamProgress';

  tearDown(() {
    final messenger =
        TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger;
    messenger.setMockMessageHandler(startScanChannel, null);
    messenger.setMockMessageHandler(getLatestCompletedChannel, null);
    messenger.setMockMessageHandler(streamProgressChannel, null);
  });

  test('PigeonWeSecureBridge startScan, streamProgress, and getLatestCompletedScan work end-to-end via real Pigeon codec', () async {
    final messenger =
        TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger;

    final expectedEvent = ScanProgressEvent(
      scanId: 'scan-real-1',
      step: 'Checking installed apps',
      progress: 1.0,
      currentLabel: 'Done',
      done: true,
    );

    final expectedSummary = ScanSummary(
      id: 'scan-real-1',
      type: ScanType.quick,
      startedAtMs: 1700000000000,
      finishedAtMs: 1700000005000,
      status: 'completed',
      skippedChecks: ['Usage access stats: not granted'],
      criticalCount: 1,
      highCount: 0,
      mediumCount: 0,
      lowCount: 0,
    );

    ScanType? capturedType;

    messenger.setMockMessageHandler(startScanChannel, (
      ByteData? message,
    ) async {
      final args =
          WeSecureHostApi.pigeonChannelCodec.decodeMessage(message) as List?;
      capturedType = args?[0] as ScanType?;
      return WeSecureHostApi.pigeonChannelCodec.encodeMessage(<Object?>[
        'scan-real-1',
      ]);
    });

    messenger.setMockMessageHandler(getLatestCompletedChannel, (
      ByteData? message,
    ) async {
      return WeSecureHostApi.pigeonChannelCodec.encodeMessage(<Object?>[
        expectedSummary,
      ]);
    });

    messenger.setMockMessageHandler(streamProgressChannel, (
      ByteData? message,
    ) async {
      final call = pigeonMethodCodec.decodeMethodCall(message);
      if (call.method == 'listen') {
        scheduleMicrotask(() {
          messenger.handlePlatformMessage(
            streamProgressChannel,
            pigeonMethodCodec.encodeSuccessEnvelope(expectedEvent),
            (_) {},
          );
        });
        return pigeonMethodCodec.encodeSuccessEnvelope(null);
      }
      if (call.method == 'cancel') {
        return pigeonMethodCodec.encodeSuccessEnvelope(null);
      }
      return null;
    });

    final bridge = PigeonWeSecureBridge();

    final scanId = await bridge.startScan(ScanType.quick);
    expect(scanId, 'scan-real-1');
    expect(capturedType, ScanType.quick);

    final event = await bridge.streamProgress().first;
    expect(event, expectedEvent);

    final latestCompleted = await bridge.getLatestCompletedScan();
    expect(latestCompleted, expectedSummary);
  });
}
