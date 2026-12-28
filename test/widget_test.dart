import 'dart:async';

import 'package:material_ui/material_ui.dart';
import 'package:flutter_test/flutter_test.dart';

import 'package:we_secure/bridge/we_secure_api.g.dart';
import 'package:we_secure/main.dart';
import 'package:we_secure/state/we_secure_controller.dart';

class FakeWeSecureBridge implements WeSecureBridge {
  bool firstRunAcknowledged = false;
  bool deleteAllDataCalled = false;
  String? lastOpenedFixId;
  String? lastTrustedPackage;
  String? lastAcknowledgedFindingId;
  int? lastAckDurationHours;
  String? lastUnacknowledgedFindingId;
  String? lastRecheckedFindingId;
  bool privacySettingsOpened = false;
  bool screenShieldEnabled = false;
  bool discreetNotificationsEnabled = true;
  int dataRetentionDays = 30;
  bool canInstallPackages = true;
  bool installSettingsOpened = false;
  String? lastOneTapDownloadUrl;
  bool cancelOneTapUpdateCalled = false;
  bool? lastCheckForUpdateForce;
  int updateCheckCount = 0;
  String? lastOpenedReleaseUrl;

  AppUpdateInfo updateInfo = AppUpdateInfo(
    currentVersion: '1.0.0',
    updateAvailable: false,
    checkedAtMs: 0,
  );

  ScanSummary? latestScan;
  ScanSummary? latestCompletedScan;
  List<ScanSummary> history = [];
  List<FindingItem> findings = [];
  List<AuditedApp> apps = [];
  List<TrustedApp> trustedApps = [];
  WatchStatus watchStatus = WatchStatus(
    enabled: false,
    supportedInBuild: false,
    statusText:
        'Live Watch is planned for Phase 4 and not active in this build.',
    scheduled: false,
    running: false,
    canNotify: true,
  );
  PermissionStatusSummary permissionStatus = PermissionStatusSummary(
    queryAllPackagesGranted: true,
    notificationsGranted: false,
    usageAccessGranted: false,
    allFilesAccessGranted: false,
  );

  final StreamController<ScanProgressEvent> _progressController =
      StreamController<ScanProgressEvent>.broadcast();
  final StreamController<UpdateInstallProgress> _updateProgressController =
      StreamController<UpdateInstallProgress>.broadcast();

  RecheckResult? nextRecheckResult;

  @override
  Future<void> cancelScan() async {}

  @override
  Future<void> deleteAllData() async {
    deleteAllDataCalled = true;
    latestScan = null;
    latestCompletedScan = null;
    history = [];
    findings = [];
    apps = [];
    trustedApps = [];
  }

  @override
  Future<List<AuditedApp>> getApps() async => apps;

  @override
  Future<List<FindingItem>> getFindings(String? scanId) async => findings;

  @override
  Future<ScanSummary?> getLatestScan() async => latestScan;

  @override
  Future<ScanSummary?> getLatestCompletedScan() async =>
      latestCompletedScan ??
      (latestScan?.status == 'completed' ? latestScan : null);

  @override
  Future<PermissionStatusSummary> getPermissionStatus() async =>
      permissionStatus;

  @override
  Future<List<ScanSummary>> getScanHistory() async => history;

  @override
  Future<List<TrustedApp>> getTrustedApps() async => trustedApps;

  @override
  Future<WatchStatus> getWatchStatus() async => watchStatus;

  @override
  Future<bool> hasAcknowledgedFirstRun() async => firstRunAcknowledged;

  @override
  Future<bool> openFix(String findingId) async {
    lastOpenedFixId = findingId;
    return true;
  }

  @override
  Future<void> acknowledgeFinding(String findingId) async {
    lastAcknowledgedFindingId = findingId;
    lastAckDurationHours = 168;
  }

  @override
  Future<void> acknowledgeFindingForHours(
    String findingId,
    int durationHours,
  ) async {
    lastAcknowledgedFindingId = findingId;
    lastAckDurationHours = durationHours;
    findings = findings
        .map(
          (f) => f.id == findingId
              ? FindingItem(
                  id: f.id,
                  scanId: f.scanId,
                  target: f.target,
                  packageName: f.packageName,
                  ruleId: f.ruleId,
                  severity: f.severity,
                  confidence: f.confidence,
                  title: f.title,
                  evidence: f.evidence,
                  fixAction: f.fixAction,
                  hasFixAction: f.hasFixAction,
                  canTrust: f.canTrust,
                  status: FindingStatus.trusted,
                  observedAtMs: f.observedAtMs,
                  manualFixSteps: f.manualFixSteps,
                )
              : f,
        )
        .toList();
  }

  @override
  Future<void> unacknowledgeFinding(String findingId) async {
    lastUnacknowledgedFindingId = findingId;
    findings = findings
        .map(
          (f) => f.id == findingId
              ? FindingItem(
                  id: f.id,
                  scanId: f.scanId,
                  target: f.target,
                  packageName: f.packageName,
                  ruleId: f.ruleId,
                  severity: f.severity,
                  confidence: f.confidence,
                  title: f.title,
                  evidence: f.evidence,
                  fixAction: f.fixAction,
                  hasFixAction: f.hasFixAction,
                  canTrust: f.canTrust,
                  status: FindingStatus.open,
                  observedAtMs: f.observedAtMs,
                  manualFixSteps: f.manualFixSteps,
                )
              : f,
        )
        .toList();
  }

  @override
  Future<RecheckResult> recheckFinding(String findingId) async {
    lastRecheckedFindingId = findingId;
    return nextRecheckResult ??
        RecheckResult(
          findingId: findingId,
          state: 'resolved',
          message: 'Verified resolved on device.',
        );
  }

  @override
  Future<bool> getScreenShieldEnabled() async => screenShieldEnabled;

  @override
  Future<void> setScreenShieldEnabled(bool enabled) async {
    screenShieldEnabled = enabled;
  }

  @override
  Future<bool> getDiscreetNotificationsEnabled() async =>
      discreetNotificationsEnabled;

  @override
  Future<void> setDiscreetNotificationsEnabled(bool enabled) async {
    discreetNotificationsEnabled = enabled;
  }

  @override
  Future<int> getDataRetentionDays() async => dataRetentionDays;

  @override
  Future<void> setDataRetentionDays(int days) async {
    dataRetentionDays = days;
  }

  @override
  Future<void> startOneTapUpdate(
    String downloadUrl,
    String sha256Url,
    String latestTag,
  ) async {
    lastOneTapDownloadUrl = downloadUrl;
    _updateProgressController.add(
      UpdateInstallProgress(
        stage: 'downloading',
        progress: 0.5,
        message: 'Downloading update...',
        done: false,
      ),
    );
    if (!canInstallPackages) {
      _updateProgressController.add(
        UpdateInstallProgress(
          stage: 'permission_required',
          progress: 1.0,
          message:
              'Allow We-Secure to install app updates in Android Settings, then tap Update & Install again.',
          done: true,
          needsInstallPermission: true,
        ),
      );
    }
  }

  @override
  Future<void> cancelOneTapUpdate() async {
    cancelOneTapUpdateCalled = true;
    _updateProgressController.add(
      UpdateInstallProgress(
        stage: 'cancelled',
        progress: 0.0,
        message: 'Update download cancelled.',
        done: true,
      ),
    );
  }

  @override
  Future<bool> canRequestPackageInstalls() async => canInstallPackages;

  @override
  Future<void> openInstallUnknownAppsSettings() async {
    installSettingsOpened = true;
  }

  @override
  Stream<UpdateInstallProgress> streamUpdateProgress() =>
      _updateProgressController.stream;

  @override
  Future<void> openPrivacySettings() async {
    privacySettingsOpened = true;
  }

  @override
  Future<void> setFirstRunAcknowledged() async {
    firstRunAcknowledged = true;
  }

  @override
  Future<WatchStatus> setWatch(bool enabled) async {
    watchStatus = WatchStatus(
      enabled: enabled,
      supportedInBuild: watchStatus.supportedInBuild,
      statusText: watchStatus.statusText,
      scheduled: enabled,
      running: false,
      canNotify: false,
    );
    return watchStatus;
  }

  @override
  Future<String> startScan(ScanType type) async {
    _progressController.add(
      ScanProgressEvent(
        scanId: 'scan-1',
        step: 'Complete',
        progress: 1.0,
        currentLabel: 'Done',
        done: true,
      ),
    );
    return 'scan-1';
  }

  @override
  Stream<ScanProgressEvent> streamProgress() => _progressController.stream;

  @override
  Future<void> trustApp(String packageName) async {
    lastTrustedPackage = packageName;
  }

  @override
  Future<void> untrustApp(String packageName) async {
    trustedApps.removeWhere((a) => a.packageName == packageName);
  }

  @override
  Future<AppUpdateInfo> checkForUpdate(bool force) async {
    updateCheckCount++;
    lastCheckForUpdateForce = force;
    return updateInfo;
  }

  @override
  Future<bool> openUpdateReleasePage(String url) async {
    lastOpenedReleaseUrl = url;
    return true;
  }

  void dispose() {
    _progressController.close();
    _updateProgressController.close();
  }
}

void main() {
  testWidgets('First Run shows honest limitations and Start Quick Scan CTA', (
    WidgetTester tester,
  ) async {
    final bridge = FakeWeSecureBridge()..firstRunAcknowledged = false;
    final controller = WeSecureController(bridge: bridge);
    addTearDown(() {
      controller.dispose();
      bridge.dispose();
    });

    await tester.pumpWidget(WeSecureApp(controller: controller));
    await tester.pumpAndSettle();

    expect(find.text('What We-Secure checks'), findsOneWidget);
    expect(find.text('What We-Secure cannot do'), findsOneWidget);
    expect(
      find.textContaining('cannot block attacks or exploits'),
      findsOneWidget,
    );
    expect(find.textContaining('cannot catch all spyware'), findsOneWidget);
    expect(find.text('Start Quick Scan'), findsOneWidget);
  });

  testWidgets(
    'Results sorts findings by severity and renders Not checked section',
    (WidgetTester tester) async {
      final bridge = FakeWeSecureBridge()
        ..firstRunAcknowledged = true
        ..latestScan = ScanSummary(
          id: 'scan-1',
          type: ScanType.quick,
          startedAtMs: 1700000000000,
          finishedAtMs: 1700000005000,
          status: 'completed',
          skippedChecks: [
            'Usage access stats: Usage Access permission not granted',
            'All-files indicator scan: All-Files access not granted',
          ],
          criticalCount: 1,
          highCount: 0,
          mediumCount: 0,
          lowCount: 1,
        )
        ..findings = [
          FindingItem(
            id: 'f-low',
            scanId: 'scan-1',
            target: 'Device Setting',
            ruleId: 'R_LOW',
            severity: Severity.low,
            confidence: Confidence.possible,
            title: 'Low Severity Finding',
            evidence: 'Low evidence',
            hasFixAction: false,
            canTrust: false,
            status: FindingStatus.open,
          ),
          FindingItem(
            id: 'f-crit',
            scanId: 'scan-1',
            target: 'Tracker App',
            packageName: 'com.example.tracker',
            ruleId: 'R_CRIT',
            severity: Severity.critical,
            confidence: Confidence.confirmed,
            title: 'Critical Severity Finding',
            evidence: 'Critical evidence',
            hasFixAction: true,
            canTrust: true,
            status: FindingStatus.open,
          ),
        ];

      final controller = WeSecureController(bridge: bridge);
      addTearDown(() {
        controller.dispose();
        bridge.dispose();
      });

      await tester.pumpWidget(WeSecureApp(controller: controller));
      await tester.pumpAndSettle();

      await tester.tap(find.text('View Results'));
      await tester.pumpAndSettle();

      final critTop = tester
          .getTopLeft(find.text('Critical Severity Finding'))
          .dy;
      final lowTop = tester.getTopLeft(find.text('Low Severity Finding')).dy;
      expect(critTop, lessThan(lowTop));

      expect(find.text('Confirmed'), findsOneWidget);
      expect(find.text('Possible'), findsOneWidget);

      await tester.scrollUntilVisible(find.text('Not checked'), 200);
      expect(find.text('Not checked'), findsOneWidget);
      expect(
        find.textContaining(
          'Usage access stats: Usage Access permission not granted',
        ),
        findsOneWidget,
      );
    },
  );

  testWidgets('Finding Detail shows safety notice and fix button', (
    WidgetTester tester,
  ) async {
    final bridge = FakeWeSecureBridge()
      ..firstRunAcknowledged = true
      ..latestScan = ScanSummary(
        id: 'scan-1',
        type: ScanType.quick,
        startedAtMs: 1700000000000,
        finishedAtMs: 1700000005000,
        status: 'completed',
        skippedChecks: [],
        criticalCount: 1,
        highCount: 0,
        mediumCount: 0,
        lowCount: 0,
      )
      ..findings = [
        FindingItem(
          id: 'f-1',
          scanId: 'scan-1',
          target: 'Suspicious Accessibility App',
          packageName: 'com.example.spy',
          ruleId: 'R_ACC',
          severity: Severity.critical,
          confidence: Confidence.likely,
          title: 'Accessibility Service Enabled',
          evidence: 'This app can read screen content.',
          hasFixAction: true,
          canTrust: true,
          status: FindingStatus.open,
        ),
      ];

    final controller = WeSecureController(bridge: bridge);
    addTearDown(() {
      controller.dispose();
      bridge.dispose();
    });

    await tester.pumpWidget(WeSecureApp(controller: controller));
    await tester.pumpAndSettle();

    await tester.tap(find.text('View Results'));
    await tester.pumpAndSettle();

    await tester.tap(find.text('Accessibility Service Enabled'));
    await tester.pumpAndSettle();

    expect(find.text('Safety notice'), findsOneWidget);
    expect(
      find.textContaining('partner or family member may be watching'),
      findsOneWidget,
    );
    expect(find.text('Review in Settings'), findsOneWidget);
    await tester.scrollUntilVisible(
      find.text('Acknowledge finding'),
      150,
      scrollable: find.byType(Scrollable).last,
    );
    expect(find.text('Acknowledge finding'), findsOneWidget);

    await tester.tap(find.text('Review in Settings'));
    await tester.pumpAndSettle();
    expect(bridge.lastOpenedFixId, 'f-1');
    await tester.ensureVisible(find.text('Acknowledge finding'));
    await tester.tap(find.text('Acknowledge finding'));
    await tester.pumpAndSettle();
    expect(bridge.lastAcknowledgedFindingId, 'f-1');
  });

  testWidgets('Apps screen filters by Accessibility chip', (
    WidgetTester tester,
  ) async {
    final bridge = FakeWeSecureBridge()
      ..firstRunAcknowledged = true
      ..apps = [
        AuditedApp(
          packageName: 'com.example.normal',
          label: 'Normal App',
          certificateHash: 'abc',
          versionCode: 1,
          versionName: '1.0',
          installSource: 'Google Play',
          isKnownStore: true,
          isSystem: false,
          hasLauncher: true,
          hasAccessibility: false,
          hasNotificationAccess: false,
          isDeviceAdmin: false,
          hasOverlay: false,
          hasAllFiles: false,
          hasCamera: false,
          hasMic: false,
          hasLocation: false,
          hasBackgroundLocation: false,
          hasMediaAccess: false,
          hasSmsAccess: false,
          isTrusted: false,
          updatedAtMs: 1700000000000,
        ),
        AuditedApp(
          packageName: 'com.example.access',
          label: 'Helper App',
          certificateHash: 'def',
          versionCode: 2,
          versionName: '2.0',
          installSource: null,
          isKnownStore: false,
          isSystem: false,
          hasLauncher: true,
          hasAccessibility: true,
          hasNotificationAccess: false,
          isDeviceAdmin: false,
          hasOverlay: false,
          hasAllFiles: false,
          hasCamera: false,
          hasMic: false,
          hasLocation: false,
          hasBackgroundLocation: false,
          hasMediaAccess: false,
          hasSmsAccess: false,
          isTrusted: false,
          updatedAtMs: 1700000000000,
        ),
      ];

    final controller = WeSecureController(bridge: bridge);
    addTearDown(() {
      controller.dispose();
      bridge.dispose();
    });

    await tester.pumpWidget(WeSecureApp(controller: controller));
    await tester.pumpAndSettle();

    await tester.tap(find.text('Apps'));
    await tester.pumpAndSettle();

    expect(find.text('Normal App'), findsOneWidget);
    expect(find.text('Helper App'), findsOneWidget);

    await tester.tap(find.widgetWithText(FilterChip, 'Accessibility'));
    await tester.pumpAndSettle();

    expect(find.text('Normal App'), findsNothing);
    expect(find.text('Helper App'), findsOneWidget);
  });

  testWidgets('Settings Delete all app data shows confirmation dialog', (
    WidgetTester tester,
  ) async {
    final bridge = FakeWeSecureBridge()..firstRunAcknowledged = true;
    final controller = WeSecureController(bridge: bridge);
    addTearDown(() {
      controller.dispose();
      bridge.dispose();
    });

    await tester.pumpWidget(WeSecureApp(controller: controller));
    await tester.pumpAndSettle();

    await tester.tap(find.text('Settings'));
    await tester.pumpAndSettle();

    await tester.scrollUntilVisible(find.text('Delete all app data'), 200);
    await tester.ensureVisible(find.text('Delete all app data'));
    await tester.pumpAndSettle();
    await tester.tap(find.text('Delete all app data'));
    await tester.pumpAndSettle();

    expect(find.text('Delete all app data?'), findsOneWidget);
    await tester.tap(find.widgetWithText(FilledButton, 'Delete'));
    await tester.pumpAndSettle();

    expect(bridge.deleteAllDataCalled, isTrue);
  });

  testWidgets(
    'Cancelled scan does not wipe previous completed results and shows banner',
    (WidgetTester tester) async {
      final completedScan = ScanSummary(
        id: 'scan-done',
        type: ScanType.quick,
        startedAtMs: 1700000000000,
        finishedAtMs: 1700000005000,
        status: 'completed',
        skippedChecks: [],
        criticalCount: 1,
        highCount: 0,
        mediumCount: 0,
        lowCount: 0,
      );
      final cancelledScan = ScanSummary(
        id: 'scan-cancelled',
        type: ScanType.complete,
        startedAtMs: 1700000010000,
        finishedAtMs: 1700000012000,
        status: 'cancelled',
        skippedChecks: [],
        criticalCount: 0,
        highCount: 0,
        mediumCount: 0,
        lowCount: 0,
      );

      final bridge = FakeWeSecureBridge()
        ..firstRunAcknowledged = true
        ..latestScan = cancelledScan
        ..latestCompletedScan = completedScan
        ..findings = [
          FindingItem(
            id: 'f-prev',
            scanId: 'scan-done',
            target: 'Previous App',
            packageName: 'com.example.prev',
            ruleId: 'R_PREV',
            severity: Severity.high,
            confidence: Confidence.confirmed,
            title: 'Previous Finding Preserved',
            evidence: 'Evidence',
            hasFixAction: false,
            canTrust: true,
            status: FindingStatus.open,
          ),
        ];

      final controller = WeSecureController(bridge: bridge);
      addTearDown(() {
        controller.dispose();
        bridge.dispose();
      });

      await tester.pumpWidget(WeSecureApp(controller: controller));
      await tester.pumpAndSettle();

      expect(
        find.textContaining(
          'Last scan was cancelled — showing results from previous completed scan',
        ),
        findsOneWidget,
      );

      await tester.tap(find.text('View Results'));
      await tester.pumpAndSettle();

      expect(
        find.textContaining(
          'Last scan was cancelled — showing results from previous completed scan',
        ),
        findsOneWidget,
      );
      expect(find.text('Previous Finding Preserved'), findsOneWidget);
    },
  );

  testWidgets('Results screen Group by app toggle groups findings by target', (
    WidgetTester tester,
  ) async {
    final bridge = FakeWeSecureBridge()
      ..firstRunAcknowledged = true
      ..latestScan = ScanSummary(
        id: 'scan-1',
        type: ScanType.quick,
        startedAtMs: 1700000000000,
        finishedAtMs: 1700000005000,
        status: 'completed',
        skippedChecks: [],
        criticalCount: 1,
        highCount: 1,
        mediumCount: 0,
        lowCount: 0,
      )
      ..findings = [
        FindingItem(
          id: 'f-1',
          scanId: 'scan-1',
          target: 'Alpha App',
          packageName: 'com.example.alpha',
          ruleId: 'R_1',
          severity: Severity.critical,
          confidence: Confidence.confirmed,
          title: 'Alpha Critical',
          evidence: 'Evidence 1',
          hasFixAction: false,
          canTrust: true,
          status: FindingStatus.open,
        ),
        FindingItem(
          id: 'f-2',
          scanId: 'scan-1',
          target: 'Beta App',
          packageName: 'com.example.beta',
          ruleId: 'R_2',
          severity: Severity.high,
          confidence: Confidence.likely,
          title: 'Beta High',
          evidence: 'Evidence 2',
          hasFixAction: false,
          canTrust: true,
          status: FindingStatus.open,
        ),
        FindingItem(
          id: 'f-3',
          scanId: 'scan-1',
          target: 'Alpha App',
          packageName: 'com.example.alpha',
          ruleId: 'R_3',
          severity: Severity.low,
          confidence: Confidence.possible,
          title: 'Alpha Low',
          evidence: 'Evidence 3',
          hasFixAction: false,
          canTrust: true,
          status: FindingStatus.open,
        ),
      ];

    final controller = WeSecureController(bridge: bridge);
    addTearDown(() {
      controller.dispose();
      bridge.dispose();
    });

    await tester.pumpWidget(WeSecureApp(controller: controller));
    await tester.pumpAndSettle();

    await tester.tap(find.text('View Results'));
    await tester.pumpAndSettle();

    await tester.tap(find.widgetWithText(FilterChip, 'Group by app'));
    await tester.pumpAndSettle();

    expect(find.text('Alpha App (2)'), findsOneWidget);
    expect(find.text('Beta App (1)'), findsOneWidget);

    final alphaLowTop = tester.getTopLeft(find.text('Alpha Low')).dy;
    final betaHighTop = tester.getTopLeft(find.text('Beta High')).dy;
    expect(alphaLowTop, lessThan(betaHighTop));
  });

  testWidgets('Settings screen lists Trusted apps and supports Untrust', (
    WidgetTester tester,
  ) async {
    final bridge = FakeWeSecureBridge()
      ..firstRunAcknowledged = true
      ..trustedApps = [
        TrustedApp(
          packageName: 'com.example.trusted',
          label: 'My Trusted App',
          certificateHash: 'hash123',
          permissions: const [],
          trustedAtMs: 1700000000000,
        ),
      ];

    final controller = WeSecureController(bridge: bridge);
    addTearDown(() {
      controller.dispose();
      bridge.dispose();
    });

    await tester.pumpWidget(WeSecureApp(controller: controller));
    await tester.pumpAndSettle();

    await tester.tap(find.text('Settings'));
    await tester.pumpAndSettle();

    await tester.scrollUntilVisible(find.text('Legacy trusted apps'), 200);
    await tester.pumpAndSettle();
    expect(find.text('Legacy trusted apps'), findsOneWidget);
    expect(find.text('My Trusted App'), findsOneWidget);
    expect(find.text('Online hash-only lookup'), findsNothing);

    await tester.ensureVisible(find.widgetWithText(TextButton, 'Untrust'));
    await tester.pumpAndSettle();
    await tester.tap(find.widgetWithText(TextButton, 'Untrust'));
    await tester.pumpAndSettle();

    expect(find.text('My Trusted App'), findsNothing);
    expect(find.text('No legacy trusted apps.'), findsOneWidget);
  });

  testWidgets(
    'HomeScreen displays update banner when updateAvailable is true',
    (WidgetTester tester) async {
      final bridge = FakeWeSecureBridge()
        ..firstRunAcknowledged = true
        ..updateInfo = AppUpdateInfo(
          currentVersion: '1.0.0',
          latestVersion: 'v1.1.0',
          updateAvailable: true,
          releaseUrl:
              'https://github.com/example/we-secure/releases/tag/v1.1.0',
          checkedAtMs: 1700000000000,
        );

      final controller = WeSecureController(bridge: bridge);
      addTearDown(() {
        controller.dispose();
        bridge.dispose();
      });

      await tester.pumpWidget(WeSecureApp(controller: controller));
      await tester.pumpAndSettle();

      expect(find.text('Update available (v1.1.0)'), findsOneWidget);
      expect(
        find.text(
          'Installed: 1.0.0. Download the latest signed APK from GitHub Releases.',
        ),
        findsOneWidget,
      );
      expect(find.text('Update & Install'), findsOneWidget);
      expect(find.text('Release page'), findsOneWidget);

      await tester.tap(find.text('Release page'));
      await tester.pumpAndSettle();

      expect(
        bridge.lastOpenedReleaseUrl,
        'https://github.com/example/we-secure/releases/tag/v1.1.0',
      );
    },
  );

  testWidgets('SettingsScreen displays App updates and Check for updates', (
    WidgetTester tester,
  ) async {
    final bridge = FakeWeSecureBridge()
      ..firstRunAcknowledged = true
      ..updateInfo = AppUpdateInfo(
        currentVersion: '1.0.0',
        latestVersion: 'v1.0.0',
        updateAvailable: false,
        checkedAtMs: 1700000000000,
      );

    final controller = WeSecureController(bridge: bridge);
    addTearDown(() {
      controller.dispose();
      bridge.dispose();
    });

    await tester.pumpWidget(WeSecureApp(controller: controller));
    await tester.pumpAndSettle();

    await tester.tap(find.text('Settings'));
    await tester.pumpAndSettle();

    await tester.scrollUntilVisible(find.text('Check for updates'), 200);
    await tester.pumpAndSettle();
    expect(find.text('App updates'), findsOneWidget);
    expect(find.text('Current version: 1.0.0'), findsOneWidget);
    expect(find.text('You are on the latest version'), findsOneWidget);
    expect(find.text('Check for updates'), findsOneWidget);

    final checksBeforeTap = bridge.updateCheckCount;

    await tester.tap(find.text('Check for updates'));
    await tester.pumpAndSettle();

    expect(bridge.lastCheckForUpdateForce, isTrue);
    expect(bridge.updateCheckCount, checksBeforeTap + 1);
    expect(find.text('App updates'), findsOneWidget);
  });

  testWidgets('Privacy shows verified evidence and opens Android review', (
    tester,
  ) async {
    final bridge = FakeWeSecureBridge()
      ..firstRunAcknowledged = true
      ..latestScan = ScanSummary(
        id: 'scan-privacy',
        type: ScanType.quick,
        startedAtMs: 1700000000000,
        finishedAtMs: 1700000005000,
        status: 'completed',
        skippedChecks: ['Other profiles unavailable'],
        criticalCount: 0,
        highCount: 0,
        mediumCount: 0,
        lowCount: 0,
      )
      ..apps = [
        AuditedApp(
          packageName: 'com.example.camera',
          label: 'Camera Helper',
          certificateHash: 'abc',
          versionCode: 1,
          versionName: '1',
          isKnownStore: true,
          isSystem: false,
          hasLauncher: true,
          hasAccessibility: false,
          hasNotificationAccess: false,
          isDeviceAdmin: false,
          hasOverlay: false,
          hasAllFiles: false,
          hasCamera: true,
          hasMic: false,
          hasLocation: false,
          hasBackgroundLocation: false,
          hasMediaAccess: false,
          hasSmsAccess: false,
          isTrusted: false,
          updatedAtMs: 1700000005000,
          evidence: const {'CAMERA': 'denied'},
        ),
      ];
    final controller = WeSecureController(bridge: bridge);
    addTearDown(() {
      controller.dispose();
      bridge.dispose();
    });
    await tester.pumpWidget(WeSecureApp(controller: controller));
    await tester.pumpAndSettle();
    await tester.tap(find.text('Privacy'));
    await tester.pumpAndSettle();
    expect(find.text('Camera: denied'), findsOneWidget);
    expect(find.textContaining('does not prove'), findsOneWidget);
    await tester.scrollUntilVisible(
      find.text('Review Android privacy settings'),
      200,
    );
    await tester.tap(find.text('Review Android privacy settings'));
    expect(bridge.privacySettingsOpened, isTrue);
  });

  testWidgets(
    'One-Tap Update & Install streams progress and requests install permission when needed',
    (tester) async {
      final bridge = FakeWeSecureBridge()
        ..firstRunAcknowledged = true
        ..canInstallPackages = false
        ..updateInfo = AppUpdateInfo(
          currentVersion: '1.0.0+5',
          latestVersion: 'v1.0.0+6',
          updateAvailable: true,
          releaseUrl:
              'https://github.com/koushik4475/we-secure/releases/tag/v1.0.0%2B6',
          downloadUrl:
              'https://github.com/koushik4475/we-secure/releases/download/v1.0.0%2B6/app-release.apk',
          sha256Url:
              'https://github.com/koushik4475/we-secure/releases/download/v1.0.0%2B6/app-release.apk.sha256',
          checkedAtMs: 1700000000000,
        );

      final controller = WeSecureController(bridge: bridge);
      addTearDown(() {
        controller.dispose();
        bridge.dispose();
      });

      await tester.pumpWidget(WeSecureApp(controller: controller));
      await tester.pumpAndSettle();

      await tester.tap(find.text('Update & Install'));
      await tester.pumpAndSettle();

      expect(find.text('Allow installs'), findsOneWidget);

      await tester.tap(find.text('Allow installs'));
      await tester.pumpAndSettle();
      expect(bridge.installSettingsOpened, isTrue);

      bridge.canInstallPackages = true;
      await controller.startOneTapUpdate();
      await tester.pumpAndSettle();
      expect(
        bridge.lastOneTapDownloadUrl,
        'https://github.com/koushik4475/we-secure/releases/download/v1.0.0%2B6/app-release.apk',
      );
    },
  );

  testWidgets(
    'SettingsScreen toggles Screen Shield and explains Screen Bridge impact',
    (tester) async {
      final bridge = FakeWeSecureBridge()..firstRunAcknowledged = true;
      final controller = WeSecureController(bridge: bridge);
      addTearDown(() {
        controller.dispose();
        bridge.dispose();
      });

      await tester.pumpWidget(WeSecureApp(controller: controller));
      await tester.pumpAndSettle();

      await tester.tap(find.text('Settings'));
      await tester.pumpAndSettle();

      await tester.scrollUntilVisible(find.text('Screen Shield'), 200);
      await tester.pumpAndSettle();

      expect(find.text('Screen Shield'), findsOneWidget);
      expect(find.textContaining('Screen Bridge'), findsOneWidget);

      await tester.tap(find.text('Screen Shield'));
      await tester.pumpAndSettle();

      expect(bridge.screenShieldEnabled, isTrue);
    },
  );

  testWidgets(
    'T17: 320dp width with 200% font scale renders Home and Results without overflow',
    (tester) async {
      tester.view.physicalSize = const Size(320, 568);
      tester.view.devicePixelRatio = 1.0;
      addTearDown(tester.view.resetPhysicalSize);
      addTearDown(tester.view.resetDevicePixelRatio);

      final bridge = FakeWeSecureBridge()
        ..firstRunAcknowledged = true
        ..latestScan = ScanSummary(
          id: 'scan-1',
          type: ScanType.quick,
          startedAtMs: 1700000000000,
          finishedAtMs: 1700000005000,
          status: 'completed',
          skippedChecks: const ['APK hash scan (Phase 4)'],
          criticalCount: 0,
          highCount: 1,
          mediumCount: 0,
          lowCount: 0,
        )
        ..findings = [
          FindingItem(
            id: 'f-high',
            scanId: 'scan-1',
            target: 'Unknown Helper App',
            packageName: 'com.example.unknown',
            ruleId: 'HIGH_UNKNOWN_PRIV',
            severity: Severity.high,
            confidence: Confidence.confirmed,
            title: 'Unknown source app has Accessibility access',
            evidence: 'Installed outside known stores with Accessibility.',
            fixAction: 'ACCESSIBILITY_SETTINGS',
            hasFixAction: true,
            canTrust: true,
            status: FindingStatus.open,
          ),
        ];

      final controller = WeSecureController(bridge: bridge);
      addTearDown(() {
        controller.dispose();
        bridge.dispose();
      });

      await tester.pumpWidget(
        MediaQuery(
          data: const MediaQueryData(textScaler: TextScaler.linear(2.0)),
          child: WeSecureApp(controller: controller),
        ),
      );
      await tester.pumpAndSettle();

      expect(tester.takeException(), isNull);

      await tester.scrollUntilVisible(find.text('View Results'), 100);
      await tester.ensureVisible(find.text('View Results'));
      await tester.pumpAndSettle();
      await tester.tap(find.text('View Results'));
      await tester.pumpAndSettle();

      expect(tester.takeException(), isNull);
    },
  );
}
