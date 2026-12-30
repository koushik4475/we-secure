import 'dart:async';

import 'package:material_ui/material_ui.dart';

import '../bridge/we_secure_api.g.dart';
import '../bridge/we_secure_api.g.dart'
    as api
    show streamHardwareChanges, streamProgress, streamUpdateProgress;

/// Abstraction over the native Android Pigeon bridge for testability.
abstract class WeSecureBridge {
  Future<String> startScan(ScanType type);
  Future<void> cancelScan();
  Future<ScanSummary?> getLatestScan();
  Future<ScanSummary?> getLatestCompletedScan();
  Future<List<ScanSummary>> getScanHistory();
  Future<List<FindingItem>> getFindings(String? scanId);
  Future<List<AuditedApp>> getApps();
  Future<List<TrustedApp>> getTrustedApps();
  Future<void> acknowledgeFinding(String findingId);
  Future<void> acknowledgeFindingForHours(String findingId, int durationHours);
  Future<void> unacknowledgeFinding(String findingId);
  Future<void> openPrivacySettings();
  Future<void> trustApp(String packageName);
  Future<void> untrustApp(String packageName);
  Future<bool> openFix(String findingId);
  Future<RecheckResult> recheckFinding(String findingId);
  Future<WatchStatus> getWatchStatus();
  Future<WatchStatus> setWatch(bool enabled);
  Future<PermissionStatusSummary> getPermissionStatus();
  Future<bool> hasAcknowledgedFirstRun();
  Future<void> setFirstRunAcknowledged();
  Future<bool> getScreenShieldEnabled();
  Future<void> setScreenShieldEnabled(bool enabled);
  Future<bool> getDiscreetNotificationsEnabled();
  Future<void> setDiscreetNotificationsEnabled(bool enabled);
  Future<int> getDataRetentionDays();
  Future<void> setDataRetentionDays(int days);
  Future<void> deleteAllData();
  Future<AppUpdateInfo> checkForUpdate(bool force);
  Future<bool> openUpdateReleasePage(String url);
  Future<void> startOneTapUpdate(
    String downloadUrl,
    String sha256Url,
    String latestTag,
  );
  Future<void> cancelOneTapUpdate();
  Future<bool> canRequestPackageInstalls();
  Future<void> openInstallUnknownAppsSettings();
  Future<WatchCoverage> getCoverage();
  Future<WatchActivityPage> getActivityPage(
    int? beforeMs,
    int limit,
    String? categoryFilter,
    WatchClassification? classificationFilter,
    String? packageNameFilter,
  );
  Future<WatchTrafficSummary> getTrafficSummary(int windowDays);
  Future<WatchCoverage> startVisibleWatch();
  Future<WatchCoverage> stopVisibleWatch();
  Future<void> reviewWatchTraffic(
    String packageName,
    String networkType,
    WatchReviewAction action,
  );
  Future<void> deleteWatchHistory();
  Future<bool> setBackgroundWatchSummaries(bool enabled);
  Future<bool> openUsageAccessSettings();
  Future<bool> openPrivacyDashboard();
  Future<bool> openAppDataUsage(String packageName);
  Future<String?> consumePendingRoute();
  Future<String?> consumeScreenCaptureNotice();
  Stream<ScanProgressEvent> streamProgress();
  Stream<UpdateInstallProgress> streamUpdateProgress();
  Stream<HardwareChangeEvent> streamHardwareChanges();
}

/// Production bridge wrapping the Pigeon-generated host API and event stream.
class PigeonWeSecureBridge implements WeSecureBridge {
  PigeonWeSecureBridge({WeSecureHostApi? hostApi})
    : _hostApi = hostApi ?? WeSecureHostApi();

  final WeSecureHostApi _hostApi;

  @override
  Future<String> startScan(ScanType type) => _hostApi.startScan(type);

  @override
  Future<void> cancelScan() => _hostApi.cancelScan();

  @override
  Future<ScanSummary?> getLatestScan() => _hostApi.getLatestScan();

  @override
  Future<ScanSummary?> getLatestCompletedScan() =>
      _hostApi.getLatestCompletedScan();

  @override
  Future<List<ScanSummary>> getScanHistory() => _hostApi.getScanHistory();

  @override
  Future<List<FindingItem>> getFindings(String? scanId) =>
      _hostApi.getFindings(scanId);

  @override
  Future<List<AuditedApp>> getApps() => _hostApi.getApps();

  @override
  Future<List<TrustedApp>> getTrustedApps() => _hostApi.getTrustedApps();

  @override
  Future<void> acknowledgeFinding(String findingId) =>
      _hostApi.acknowledgeFinding(findingId);

  @override
  Future<void> acknowledgeFindingForHours(
    String findingId,
    int durationHours,
  ) => _hostApi.acknowledgeFindingForHours(findingId, durationHours);

  @override
  Future<void> unacknowledgeFinding(String findingId) =>
      _hostApi.unacknowledgeFinding(findingId);

  @override
  Future<void> openPrivacySettings() => _hostApi.openPrivacySettings();

  @override
  Future<void> trustApp(String packageName) => _hostApi.trustApp(packageName);

  @override
  Future<void> untrustApp(String packageName) =>
      _hostApi.untrustApp(packageName);

  @override
  Future<bool> openFix(String findingId) => _hostApi.openFix(findingId);

  @override
  Future<RecheckResult> recheckFinding(String findingId) =>
      _hostApi.recheckFinding(findingId);

  @override
  Future<WatchStatus> getWatchStatus() => _hostApi.getWatchStatus();

  @override
  Future<WatchStatus> setWatch(bool enabled) => _hostApi.setWatch(enabled);

  @override
  Future<PermissionStatusSummary> getPermissionStatus() =>
      _hostApi.getPermissionStatus();

  @override
  Future<bool> hasAcknowledgedFirstRun() => _hostApi.hasAcknowledgedFirstRun();

  @override
  Future<void> setFirstRunAcknowledged() => _hostApi.setFirstRunAcknowledged();

  @override
  Future<bool> getScreenShieldEnabled() => _hostApi.getScreenShieldEnabled();

  @override
  Future<void> setScreenShieldEnabled(bool enabled) =>
      _hostApi.setScreenShieldEnabled(enabled);

  @override
  Future<bool> getDiscreetNotificationsEnabled() =>
      _hostApi.getDiscreetNotificationsEnabled();

  @override
  Future<void> setDiscreetNotificationsEnabled(bool enabled) =>
      _hostApi.setDiscreetNotificationsEnabled(enabled);

  @override
  Future<int> getDataRetentionDays() => _hostApi.getDataRetentionDays();

  @override
  Future<void> setDataRetentionDays(int days) =>
      _hostApi.setDataRetentionDays(days);

  @override
  Future<void> deleteAllData() => _hostApi.deleteAllData();

  @override
  Future<AppUpdateInfo> checkForUpdate(bool force) =>
      _hostApi.checkForUpdate(force);

  @override
  Future<bool> openUpdateReleasePage(String url) =>
      _hostApi.openUpdateReleasePage(url);

  @override
  Future<void> startOneTapUpdate(
    String downloadUrl,
    String sha256Url,
    String latestTag,
  ) => _hostApi.startOneTapUpdate(downloadUrl, sha256Url, latestTag);

  @override
  Future<void> cancelOneTapUpdate() => _hostApi.cancelOneTapUpdate();

  @override
  Future<bool> canRequestPackageInstalls() =>
      _hostApi.canRequestPackageInstalls();

  @override
  Future<void> openInstallUnknownAppsSettings() =>
      _hostApi.openInstallUnknownAppsSettings();

  @override
  Future<WatchCoverage> getCoverage() => _hostApi.getCoverage();

  @override
  Future<WatchActivityPage> getActivityPage(
    int? beforeMs,
    int limit,
    String? categoryFilter,
    WatchClassification? classificationFilter,
    String? packageNameFilter,
  ) => _hostApi.getActivityPage(
    beforeMs,
    limit,
    categoryFilter,
    classificationFilter,
    packageNameFilter,
  );

  @override
  Future<WatchTrafficSummary> getTrafficSummary(int windowDays) =>
      _hostApi.getTrafficSummary(windowDays);

  @override
  Future<WatchCoverage> startVisibleWatch() => _hostApi.startVisibleWatch();

  @override
  Future<WatchCoverage> stopVisibleWatch() => _hostApi.stopVisibleWatch();

  @override
  Future<void> reviewWatchTraffic(
    String packageName,
    String networkType,
    WatchReviewAction action,
  ) => _hostApi.reviewWatchTraffic(packageName, networkType, action);

  @override
  Future<void> deleteWatchHistory() => _hostApi.deleteWatchHistory();

  @override
  Future<bool> setBackgroundWatchSummaries(bool enabled) =>
      _hostApi.setBackgroundWatchSummaries(enabled);

  @override
  Future<bool> openUsageAccessSettings() => _hostApi.openUsageAccessSettings();

  @override
  Future<bool> openPrivacyDashboard() => _hostApi.openPrivacyDashboard();

  @override
  Future<bool> openAppDataUsage(String packageName) =>
      _hostApi.openAppDataUsage(packageName);

  @override
  Future<String?> consumePendingRoute() => _hostApi.consumePendingRoute();

  @override
  Future<String?> consumeScreenCaptureNotice() =>
      _hostApi.consumeScreenCaptureNotice();

  @override
  Stream<ScanProgressEvent> streamProgress() => api.streamProgress();

  @override
  Stream<UpdateInstallProgress> streamUpdateProgress() =>
      api.streamUpdateProgress();

  @override
  Stream<HardwareChangeEvent> streamHardwareChanges() =>
      api.streamHardwareChanges();
}

/// Central application state controller for We-Secure.
class WeSecureController extends ChangeNotifier {
  WeSecureController({WeSecureBridge? bridge})
    : _bridge = bridge ?? PigeonWeSecureBridge() {
    _lifecycleListener = AppLifecycleListener(onResume: _handleAppResumed);
  }

  final WeSecureBridge _bridge;
  AppLifecycleListener? _lifecycleListener;
  StreamSubscription<ScanProgressEvent>? _progressSub;
  StreamSubscription<UpdateInstallProgress>? _updateProgressSub;
  StreamSubscription<HardwareChangeEvent>? _hardwareSub;

  bool _acknowledgedFirstRun = false;
  bool _isLoading = true;
  bool _isScanning = false;
  bool _isCheckingForUpdate = false;
  bool _isInstallingUpdate = false;
  bool _pendingSettingsRecheck = false;
  bool _screenShieldEnabled = false;
  bool _discreetNotificationsEnabled = true;
  int _dataRetentionDays = 30;
  ThemeMode _themeMode = ThemeMode.dark;
  String? _errorMessage;
  String? _screenCaptureNotice;
  String? _pendingRoute;

  ScanSummary? _latestScan;
  ScanSummary? _latestCompletedScan;
  List<ScanSummary> _history = const [];
  List<FindingItem> _findings = const [];
  List<AuditedApp> _apps = const [];
  List<TrustedApp> _trustedApps = const [];
  WatchStatus? _watchStatus;
  PermissionStatusSummary? _permissionStatus;
  ScanProgressEvent? _scanProgress;
  AppUpdateInfo? _updateInfo;
  UpdateInstallProgress? _updateInstallProgress;

  static const int watchPageSize = 50;
  static const int _maxHardwareEvents = 100;

  int _watchGeneration = 0;
  WatchCoverage? _watchCoverage;
  List<WatchActivityItem> _watchActivity = const [];
  int? _watchNextCursorMs;
  bool _watchHasMore = false;
  bool _isLoadingWatch = false;
  bool _isLoadingMoreWatchActivity = false;
  WatchTrafficSummary? _watchTrafficSummary;
  List<HardwareChangeEvent> _hardwareEvents = const [];
  int _incidentWindowDays = 1;
  bool _isWatchVisible = false;
  bool _usageAccessDisclosureDismissed = false;

  bool get acknowledgedFirstRun => _acknowledgedFirstRun;
  bool get isLoading => _isLoading;
  bool get isScanning => _isScanning;
  bool get isCheckingForUpdate => _isCheckingForUpdate;
  bool get isInstallingUpdate => _isInstallingUpdate;
  bool get screenShieldEnabled => _screenShieldEnabled;
  bool get discreetNotificationsEnabled => _discreetNotificationsEnabled;
  int get dataRetentionDays => _dataRetentionDays;
  ThemeMode get themeMode => _themeMode;
  String? get errorMessage => _errorMessage;
  String? get screenCaptureNotice => _screenCaptureNotice;
  String? get pendingRoute => _pendingRoute;

  ScanSummary? get latestScan => _latestScan;
  ScanSummary? get latestCompletedScan => _latestCompletedScan;
  List<ScanSummary> get history => _history;
  List<FindingItem> get findings => _findings;
  List<AuditedApp> get apps => _apps;
  List<TrustedApp> get trustedApps => _trustedApps;
  WatchStatus? get watchStatus => _watchStatus;
  PermissionStatusSummary? get permissionStatus => _permissionStatus;
  ScanProgressEvent? get scanProgress => _scanProgress;
  AppUpdateInfo? get updateInfo => _updateInfo;
  UpdateInstallProgress? get updateInstallProgress => _updateInstallProgress;
  WatchCoverage? get watchCoverage => _watchCoverage;
  List<WatchActivityItem> get watchActivity => _watchActivity;
  bool get watchHasMore => _watchHasMore;
  bool get isLoadingWatch => _isLoadingWatch;
  bool get isLoadingMoreWatchActivity => _isLoadingMoreWatchActivity;
  WatchTrafficSummary? get watchTrafficSummary => _watchTrafficSummary;
  List<HardwareChangeEvent> get hardwareEvents => _hardwareEvents;
  int get incidentWindowDays => _incidentWindowDays;
  bool get isWatchVisible => _isWatchVisible;
  bool get usageAccessDisclosureDismissed => _usageAccessDisclosureDismissed;

  String get lastRefreshAge {
    final ms = _watchCoverage?.lastRefreshMs ?? _watchCoverage?.observedAtMs;
    if (ms == null || ms <= 0) return 'Never';
    final diffMs = DateTime.now().millisecondsSinceEpoch - ms;
    if (diffMs < 60000) return 'Just now';
    final minutes = diffMs ~/ 60000;
    if (minutes < 60) return '${minutes}m ago';
    final hours = minutes ~/ 60;
    if (hours < 24) return '${hours}h ago';
    final days = hours ~/ 24;
    return '${days}d ago';
  }

  void clearError() {
    if (_errorMessage == null) return;
    _errorMessage = null;
    notifyListeners();
  }

  void dismissScreenCaptureNotice() {
    if (_screenCaptureNotice == null) return;
    _screenCaptureNotice = null;
    notifyListeners();
  }

  void clearPendingRoute() {
    if (_pendingRoute == null) return;
    _pendingRoute = null;
    notifyListeners();
  }

  int _loadGeneration = 0;

  Future<void> loadAll() async {
    final generation = ++_loadGeneration;
    _isLoading = true;
    _errorMessage = null;
    notifyListeners();

    try {
      final results = await Future.wait<dynamic>([
        _bridge.hasAcknowledgedFirstRun(),
        _bridge.getLatestScan(),
        _bridge.getLatestCompletedScan(),
        _bridge.getScanHistory(),
        _bridge.getApps(),
        _bridge.getTrustedApps(),
        _bridge.getWatchStatus(),
        _bridge.getPermissionStatus(),
        _bridge.getScreenShieldEnabled(),
        _bridge.getDiscreetNotificationsEnabled(),
        _bridge.getDataRetentionDays(),
        _bridge.consumePendingRoute(),
        _bridge.consumeScreenCaptureNotice(),
      ]);

      if (_disposed || generation != _loadGeneration) return;
      _acknowledgedFirstRun = results[0] as bool;
      _latestScan = results[1] as ScanSummary?;
      _latestCompletedScan = results[2] as ScanSummary?;
      _history = List<ScanSummary>.unmodifiable(
        results[3] as List<ScanSummary>,
      );
      _apps = List<AuditedApp>.unmodifiable(results[4] as List<AuditedApp>);
      _trustedApps = List<TrustedApp>.unmodifiable(
        results[5] as List<TrustedApp>,
      );
      _watchStatus = results[6] as WatchStatus;
      _permissionStatus = results[7] as PermissionStatusSummary;
      _screenShieldEnabled = results[8] as bool;
      _discreetNotificationsEnabled = results[9] as bool;
      _dataRetentionDays = results[10] as int;
      final pendingRoute = results[11] as String?;
      if (pendingRoute != null && pendingRoute.isNotEmpty) {
        _pendingRoute = pendingRoute;
      }
      final captureNotice = results[12] as String?;
      if (captureNotice != null && captureNotice.isNotEmpty) {
        _screenCaptureNotice = captureNotice;
      }

      if (_latestCompletedScan != null) {
        final rawFindings = await _bridge.getFindings(_latestCompletedScan!.id);
        if (_disposed || generation != _loadGeneration) return;
        _findings = List<FindingItem>.unmodifiable(_sortFindings(rawFindings));
      } else {
        _findings = const [];
      }
    } catch (_) {
      if (generation == _loadGeneration) {
        _errorMessage = 'Could not load security data.';
      }
    } finally {
      if (generation == _loadGeneration) {
        _isLoading = false;
        notifyListeners();
      }
    }

    if (!_disposed &&
        _acknowledgedFirstRun &&
        _updateInfo == null &&
        generation == _loadGeneration) {
      unawaited(checkForUpdate(force: false));
    }

    if (!_disposed && generation == _loadGeneration) {
      unawaited(refreshLiveWatchData(coverageOnly: true));
    }
  }

  Future<void> checkForUpdate({bool force = false}) async {
    if (_isCheckingForUpdate) return;
    _isCheckingForUpdate = true;
    notifyListeners();

    try {
      _updateInfo = await _bridge.checkForUpdate(force);
    } catch (_) {
      if (force) {
        _errorMessage =
            'Could not check for updates. Check your connection and try again.';
      }
    } finally {
      _isCheckingForUpdate = false;
      notifyListeners();
    }
  }

  Future<bool> openUpdateReleasePage() async {
    final url = _updateInfo?.releaseUrl ?? _updateInfo?.downloadUrl;
    if (url == null || url.isEmpty) return false;
    try {
      return await _bridge.openUpdateReleasePage(url);
    } catch (_) {
      _errorMessage = 'Could not open the release page in your browser.';
      notifyListeners();
      return false;
    }
  }

  Future<void> startOneTapUpdate() async {
    if (_isInstallingUpdate) return;
    final info = _updateInfo;
    if (info == null || !info.updateAvailable) return;

    final downloadUrl = info.downloadUrl;
    final sha256Url = info.sha256Url;
    final latestTag = info.latestVersion;
    if (downloadUrl == null ||
        downloadUrl.isEmpty ||
        sha256Url == null ||
        sha256Url.isEmpty ||
        latestTag == null ||
        latestTag.isEmpty) {
      _errorMessage =
          'Automatic install is unavailable for this release. Use the release page instead.';
      notifyListeners();
      return;
    }

    _errorMessage = null;

    try {
      final canInstall = await _bridge.canRequestPackageInstalls();
      if (_disposed) return;
      if (!canInstall) {
        _isInstallingUpdate = false;
        _updateInstallProgress = UpdateInstallProgress(
          stage: 'permission',
          progress: 0.0,
          message: 'Allow We-Secure to install updates in Android Settings.',
          done: true,
          needsInstallPermission: true,
        );
        notifyListeners();
        return;
      }
    } catch (_) {
      _errorMessage = 'Could not verify install permission. Please try again.';
      notifyListeners();
      return;
    }

    _isInstallingUpdate = true;
    _updateInstallProgress = UpdateInstallProgress(
      stage: 'downloading',
      progress: 0.0,
      message: 'Starting update download...',
      done: false,
    );
    notifyListeners();

    await _updateProgressSub?.cancel();
    _updateProgressSub = _bridge.streamUpdateProgress().listen(
      (event) {
        if (_disposed) return;
        _updateInstallProgress = event;
        if (event.done) {
          _isInstallingUpdate = false;
          unawaited(_updateProgressSub?.cancel());
          _updateProgressSub = null;
          if (event.error != null && event.error!.isNotEmpty) {
            _errorMessage = _safeUpdateErrorMessage(event.error!);
          }
        }
        notifyListeners();
      },
      onError: (_) {
        if (_disposed) return;
        _isInstallingUpdate = false;
        _updateInstallProgress = UpdateInstallProgress(
          stage: 'error',
          progress: 0.0,
          message: 'Update download failed. Please try again.',
          done: true,
          error: 'Update failed',
        );
        _errorMessage =
            'Could not download or verify the update. Please try again.';
        unawaited(_updateProgressSub?.cancel());
        _updateProgressSub = null;
        notifyListeners();
      },
      onDone: () {
        if (_disposed) return;
        if (_isInstallingUpdate) {
          _isInstallingUpdate = false;
          _updateProgressSub = null;
          notifyListeners();
        }
      },
    );

    try {
      await _bridge.startOneTapUpdate(downloadUrl, sha256Url, latestTag);
    } catch (_) {
      if (_disposed) return;
      _isInstallingUpdate = false;
      _updateInstallProgress = UpdateInstallProgress(
        stage: 'error',
        progress: 0.0,
        message: 'Could not start update. Please try again.',
        done: true,
        error: 'Update failed',
      );
      _errorMessage =
          'Could not start the update. Check your connection and try again.';
      await _updateProgressSub?.cancel();
      _updateProgressSub = null;
      notifyListeners();
    }
  }

  Future<void> cancelOneTapUpdate() async {
    try {
      await _bridge.cancelOneTapUpdate();
    } catch (_) {
      _errorMessage = 'Could not cancel the update download.';
    } finally {
      await _updateProgressSub?.cancel();
      _updateProgressSub = null;
      _isInstallingUpdate = false;
      _updateInstallProgress = null;
      notifyListeners();
    }
  }

  Future<void> openInstallUnknownAppsSettings() async {
    try {
      await _bridge.openInstallUnknownAppsSettings();
    } catch (_) {
      _errorMessage =
          'Open Android Settings and allow We-Secure to install unknown apps.';
      notifyListeners();
    }
  }

  static String _safeUpdateErrorMessage(String raw) {
    final lower = raw.toLowerCase();
    if (lower.contains('sha') ||
        lower.contains('checksum') ||
        lower.contains('verify') ||
        lower.contains('signature')) {
      return 'Update verification failed. The downloaded file did not match its security checksum.';
    }
    if (lower.contains('permission') || lower.contains('install')) {
      return 'Install permission is required to apply the update.';
    }
    if (lower.contains('cancel')) {
      return 'Update download cancelled.';
    }
    if (lower.contains('rate') ||
        lower.contains('403') ||
        lower.contains('429')) {
      return 'GitHub rate limit reached. Please try again later.';
    }
    return 'Update could not be completed. Check your connection and try again.';
  }

  Future<void> acknowledgeFirstRun() async {
    await _bridge.setFirstRunAcknowledged();
    _acknowledgedFirstRun = true;
    notifyListeners();
  }

  Future<void> startScan(ScanType type) async {
    if (_isScanning) return;

    _errorMessage = null;
    _isScanning = true;
    _scanProgress = ScanProgressEvent(
      scanId: '',
      step: 'Preparing scan',
      progress: 0.0,
      currentLabel: type == ScanType.quick ? 'Quick Scan' : 'Complete Scan',
      done: false,
    );
    notifyListeners();

    await _progressSub?.cancel();
    String? activeId;
    final early = <String, ScanProgressEvent>{};
    void receive(ScanProgressEvent event) {
      if (!_isScanning || _disposed) return;
      if (activeId == null) {
        early[event.scanId] = event;
        return;
      }
      if (activeId != event.scanId) return;
      _scanProgress = event;
      notifyListeners();
      if (event.done) unawaited(_finishScan(event.error));
    }

    _progressSub = _bridge.streamProgress().listen(
      receive,
      onError: (_) {
        _finishScan('Scan interrupted. Please retry.');
      },
      onDone: () {
        if (_isScanning) {
          _finishScan();
        }
      },
    );

    try {
      final scanId = await _bridge.startScan(type);
      if (_disposed || !_isScanning) return;
      activeId = scanId;
      final pending = early[scanId];
      early.clear();
      if (pending != null) {
        receive(pending);
      } else if (_scanProgress != null && _scanProgress!.scanId.isEmpty) {
        _scanProgress = ScanProgressEvent(
          scanId: scanId,
          step: _scanProgress!.step,
          progress: _scanProgress!.progress,
          currentLabel: _scanProgress!.currentLabel,
          done: _scanProgress!.done,
          error: _scanProgress!.error,
          processedCount: _scanProgress!.processedCount,
          totalCount: _scanProgress!.totalCount,
        );
        notifyListeners();
      }
    } catch (_) {
      await _finishScan(
        'Could not start the audit. Check for an active scan and retry.',
      );
    }
  }

  Future<void> _finishScan([String? error]) async {
    if (!_isScanning) return;
    _isScanning = false;
    final subscription = _progressSub;
    _progressSub = null;
    await subscription?.cancel();
    if (_disposed) return;
    await loadAll();
    if (error != null && error.isNotEmpty) {
      _errorMessage = _safeScanErrorMessage(error);
      notifyListeners();
    }
  }

  static String _safeScanErrorMessage(String raw) {
    final lower = raw.toLowerCase();
    if (lower.contains('interrupted')) {
      return 'Scan interrupted. Please retry.';
    }
    if (lower.contains('cancel')) {
      return 'Scan cancelled.';
    }
    if (lower.contains('active scan')) {
      return 'Could not start the audit. Check for an active scan and retry.';
    }
    return 'Scan could not be completed. Please retry.';
  }

  Future<void> cancelScan() async {
    if (!_isScanning) return;
    try {
      await _bridge.cancelScan();
    } catch (_) {
      _errorMessage = 'Could not cancel the scan. Please try again.';
    } finally {
      await _finishScan();
    }
  }

  Future<List<FindingItem>> findingsAt(String scanId) =>
      _bridge.getFindings(scanId);

  Future<void> acknowledgeFinding(String findingId) async {
    try {
      await _bridge.acknowledgeFinding(findingId);
      await loadAll();
    } catch (_) {
      _errorMessage =
          'Could not acknowledge this finding. Scan again to verify the app.';
      notifyListeners();
    }
  }

  Future<void> acknowledgeFindingForHours(
    String findingId,
    int durationHours,
  ) async {
    try {
      await _bridge.acknowledgeFindingForHours(findingId, durationHours);
      await loadAll();
    } catch (_) {
      _errorMessage =
          'Could not acknowledge this finding. Scan again to verify the app.';
      notifyListeners();
    }
  }

  Future<void> unacknowledgeFinding(String findingId) async {
    try {
      await _bridge.unacknowledgeFinding(findingId);
      await loadAll();
    } catch (_) {
      _errorMessage = 'Could not undo acknowledgement for this finding.';
      notifyListeners();
    }
  }

  Future<RecheckResult?> recheckFinding(String findingId) async {
    try {
      final result = await _bridge.recheckFinding(findingId);
      if (_disposed) return null;
      if (result.updatedFinding != null) {
        final updated = result.updatedFinding!;
        final idx = _findings.indexWhere((f) => f.id == updated.id);
        if (idx >= 0) {
          final copy = List<FindingItem>.from(_findings);
          copy[idx] = updated;
          _findings = List<FindingItem>.unmodifiable(_sortFindings(copy));
        }
      }
      notifyListeners();
      return result;
    } catch (_) {
      _errorMessage =
          'Could not recheck this finding right now. Please try again.';
      notifyListeners();
      return null;
    }
  }

  Future<void> openPrivacySettings() async {
    try {
      await _bridge.openPrivacySettings();
    } catch (_) {
      _errorMessage =
          'Open Android Settings, then Privacy to review recent access.';
      notifyListeners();
    }
  }

  Future<void> trustApp(String packageName) async {
    try {
      await _bridge.trustApp(packageName);
      await loadAll();
    } catch (_) {
      _errorMessage =
          'Could not update trusted app status. Please try again.';
      notifyListeners();
    }
  }

  Future<void> untrustApp(String packageName) async {
    try {
      await _bridge.untrustApp(packageName);
      await loadAll();
    } catch (_) {
      _errorMessage = 'Could not remove this app from the trusted list.';
      notifyListeners();
    }
  }

  Future<bool> openFix(String findingId) async {
    try {
      final opened = await _bridge.openFix(findingId);
      if (opened) {
        _pendingSettingsRecheck = true;
      }
      return opened;
    } catch (_) {
      _errorMessage = 'Could not open Android Settings for this item.';
      notifyListeners();
      return false;
    }
  }

  Future<void> setWatch(bool enabled) async {
    try {
      _watchStatus = await _bridge.setWatch(enabled);
      notifyListeners();
    } catch (_) {
      _errorMessage = 'Could not update Guardian settings. Please try again.';
      notifyListeners();
    }
  }

  Future<void> setScreenShieldEnabled(bool enabled) async {
    try {
      await _bridge.setScreenShieldEnabled(enabled);
      _screenShieldEnabled = enabled;
      notifyListeners();
    } catch (_) {
      _errorMessage = 'Could not update Screen Shield setting.';
      notifyListeners();
    }
  }

  Future<void> setDiscreetNotificationsEnabled(bool enabled) async {
    try {
      await _bridge.setDiscreetNotificationsEnabled(enabled);
      _discreetNotificationsEnabled = enabled;
      notifyListeners();
    } catch (_) {
      _errorMessage = 'Could not update notification preference.';
      notifyListeners();
    }
  }

  Future<void> setDataRetentionDays(int days) async {
    try {
      await _bridge.setDataRetentionDays(days);
      _dataRetentionDays = days;
      notifyListeners();
    } catch (_) {
      _errorMessage = 'Could not update data retention period.';
      notifyListeners();
    }
  }

  void setThemeMode(ThemeMode mode) {
    if (_themeMode == mode) return;
    _themeMode = mode;
    notifyListeners();
  }

  void dismissUsageAccessDisclosure() {
    if (_usageAccessDisclosureDismissed) return;
    _usageAccessDisclosureDismissed = true;
    notifyListeners();
  }

  Future<void> refreshLiveWatchData({bool coverageOnly = false}) async {
    final generation = ++_watchGeneration;
    if (!coverageOnly) {
      _isLoadingWatch = true;
      notifyListeners();
    }

    try {
      if (coverageOnly) {
        final coverage = await _bridge.getCoverage();
        if (_disposed || generation != _watchGeneration) return;
        _watchCoverage = coverage;
        notifyListeners();
        return;
      }

      final results = await Future.wait<dynamic>([
        _bridge.getCoverage(),
        _bridge.getActivityPage(null, watchPageSize, null, null, null),
        _bridge.getTrafficSummary(_incidentWindowDays),
      ]);

      if (_disposed || generation != _watchGeneration) return;
      final coverage = results[0] as WatchCoverage;
      final page = results[1] as WatchActivityPage;
      final traffic = results[2] as WatchTrafficSummary;

      _watchCoverage = coverage;
      _watchActivity = List<WatchActivityItem>.unmodifiable(page.items);
      _watchNextCursorMs = page.nextCursorMs;
      _watchHasMore = page.hasMore;
      _watchTrafficSummary = traffic;
    } catch (_) {
      // Live Watch failures should not break Home rendering.
    } finally {
      if (!_disposed && generation == _watchGeneration) {
        _isLoadingWatch = false;
        notifyListeners();
      }
    }
  }

  Future<void> loadMoreWatchActivity() async {
    if (_isLoadingMoreWatchActivity || !_watchHasMore) return;
    final generation = _watchGeneration;
    _isLoadingMoreWatchActivity = true;
    notifyListeners();

    try {
      final page = await _bridge.getActivityPage(
        _watchNextCursorMs,
        watchPageSize,
        null,
        null,
        null,
      );
      if (_disposed || generation != _watchGeneration) return;
      final existingIds = _watchActivity.map((e) => e.id).toSet();
      final merged = List<WatchActivityItem>.from(_watchActivity)
        ..addAll(page.items.where((e) => !existingIds.contains(e.id)));
      _watchActivity = List<WatchActivityItem>.unmodifiable(merged);
      _watchNextCursorMs = page.nextCursorMs;
      _watchHasMore = page.hasMore;
    } catch (_) {
      // Non-fatal pagination error.
    } finally {
      if (!_disposed && generation == _watchGeneration) {
        _isLoadingMoreWatchActivity = false;
        notifyListeners();
      }
    }
  }

  Future<void> startVisibleWatch() async {
    if (_disposed) return;
    final generation = ++_watchGeneration;
    _isWatchVisible = true;
    notifyListeners();

    await _hardwareSub?.cancel();
    _hardwareSub = _bridge.streamHardwareChanges().listen((event) {
      if (_disposed) return;
      final updated = <HardwareChangeEvent>[event, ..._hardwareEvents];
      if (updated.length > _maxHardwareEvents) {
        updated.removeRange(_maxHardwareEvents, updated.length);
      }
      _hardwareEvents = List<HardwareChangeEvent>.unmodifiable(updated);
      notifyListeners();
    }, onError: (_) {});

    try {
      final coverage = await _bridge.startVisibleWatch();
      if (_disposed || generation != _watchGeneration) return;
      _watchCoverage = coverage;
    } catch (_) {
      // Continue loading cached data even if foreground watch start fails.
    }
    if (!_disposed && generation == _watchGeneration) {
      await refreshLiveWatchData();
    }
  }

  Future<void> stopVisibleWatch() async {
    final generation = ++_watchGeneration;
    _isWatchVisible = false;
    await _hardwareSub?.cancel();
    _hardwareSub = null;
    notifyListeners();
    try {
      final coverage = await _bridge.stopVisibleWatch();
      if (!_disposed && generation == _watchGeneration) {
        _watchCoverage = coverage;
        notifyListeners();
      }
    } catch (_) {
      // Non-fatal on pause/dispose.
    }
  }

  Future<void> setIncidentWindowDays(int days) async {
    final normalized = days == 7 ? 7 : 1;
    if (_incidentWindowDays == normalized && _watchTrafficSummary != null) {
      return;
    }
    _incidentWindowDays = normalized;
    notifyListeners();

    final generation = _watchGeneration;
    try {
      final summary = await _bridge.getTrafficSummary(normalized);
      if (_disposed || generation != _watchGeneration) return;
      _watchTrafficSummary = summary;
      notifyListeners();
    } catch (_) {
      _errorMessage = 'Could not load traffic summary for this window.';
      notifyListeners();
    }
  }

  Future<void> reviewWatchTraffic(
    String packageName,
    String networkType,
    WatchReviewAction action,
  ) async {
    final generation = _watchGeneration;
    try {
      await _bridge.reviewWatchTraffic(packageName, networkType, action);
      final summary = await _bridge.getTrafficSummary(_incidentWindowDays);
      if (_disposed || generation != _watchGeneration) return;
      _watchTrafficSummary = summary;
      notifyListeners();
    } catch (_) {
      _errorMessage = 'Could not update review status.';
      notifyListeners();
    }
  }

  Future<void> deleteWatchHistory() async {
    final generation = ++_watchGeneration;
    try {
      await _bridge.deleteWatchHistory();
      if (_disposed || generation != _watchGeneration) return;
      _watchActivity = const [];
      _watchNextCursorMs = null;
      _watchHasMore = false;
      _watchTrafficSummary = null;
      _hardwareEvents = const [];
      notifyListeners();
      await refreshLiveWatchData();
    } catch (_) {
      _errorMessage = 'Could not clear Live Watch history. Please try again.';
      notifyListeners();
    }
  }

  Future<void> setBackgroundWatchSummaries(bool enabled) async {
    try {
      await _bridge.setBackgroundWatchSummaries(enabled);
      final coverage = await _bridge.getCoverage();
      if (_disposed) return;
      _watchCoverage = coverage;
      notifyListeners();
    } catch (_) {
      _errorMessage = 'Could not update Live Watch background summary setting.';
      notifyListeners();
    }
  }

  Future<bool> openUsageAccessSettings() async {
    try {
      return await _bridge.openUsageAccessSettings();
    } catch (_) {
      _errorMessage = 'Could not open Android Usage Access settings.';
      notifyListeners();
      return false;
    }
  }

  Future<bool> openPrivacyDashboard() async {
    try {
      return await _bridge.openPrivacyDashboard();
    } catch (_) {
      _errorMessage = 'Could not open Android Privacy Dashboard.';
      notifyListeners();
      return false;
    }
  }

  Future<bool> openAppDataUsage(String packageName) async {
    try {
      return await _bridge.openAppDataUsage(packageName);
    } catch (_) {
      _errorMessage = 'Could not open Android data usage settings.';
      notifyListeners();
      return false;
    }
  }

  Future<List<WatchActivityItem>> getAppWatchActivity(String packageName) async {
    try {
      final page = await _bridge.getActivityPage(
        null,
        watchPageSize,
        null,
        null,
        packageName,
      );
      return page.items;
    } catch (_) {
      return const [];
    }
  }

  Future<void> deleteAllData() async {
    try {
      ++_loadGeneration;
      ++_watchGeneration;
      _isScanning = false;
      _isInstallingUpdate = false;
      _isWatchVisible = false;
      await _progressSub?.cancel();
      _progressSub = null;
      await _updateProgressSub?.cancel();
      _updateProgressSub = null;
      await _hardwareSub?.cancel();
      _hardwareSub = null;
      await _bridge.deleteAllData();
      _updateInfo = null;
      _updateInstallProgress = null;
      _pendingSettingsRecheck = false;
      _screenShieldEnabled = false;
      _discreetNotificationsEnabled = true;
      _dataRetentionDays = 30;
      _themeMode = ThemeMode.dark;
      _latestScan = null;
      _latestCompletedScan = null;
      _history = const [];
      _findings = const [];
      _apps = const [];
      _trustedApps = const [];
      _scanProgress = null;
      _watchCoverage = null;
      _watchActivity = const [];
      _watchNextCursorMs = null;
      _watchHasMore = false;
      _watchTrafficSummary = null;
      _hardwareEvents = const [];
      _incidentWindowDays = 1;
      _usageAccessDisclosureDismissed = false;
      _screenCaptureNotice = null;
      _pendingRoute = null;
      await loadAll();
    } catch (_) {
      _errorMessage = 'Could not delete local app data. Please try again.';
      notifyListeners();
    }
  }

  Future<void> _handleAppResumed() async {
    if (_isScanning) return;
    if (_pendingSettingsRecheck) {
      _pendingSettingsRecheck = false;
      await startScan(_latestCompletedScan?.type ?? ScanType.quick);
      return;
    }
    await _refreshAfterResume();
  }

  Future<void> _refreshAfterResume() async {
    try {
      final latest = await _bridge.getLatestScan();
      final latestCompleted = await _bridge.getLatestCompletedScan();
      final rawFindings = latestCompleted != null
          ? await _bridge.getFindings(latestCompleted.id)
          : const <FindingItem>[];
      final perms = await _bridge.getPermissionStatus();
      final apps = await _bridge.getApps();
      _watchStatus = await _bridge.getWatchStatus();
      _history = List.unmodifiable(await _bridge.getScanHistory());
      _screenShieldEnabled = await _bridge.getScreenShieldEnabled();
      _discreetNotificationsEnabled =
          await _bridge.getDiscreetNotificationsEnabled();
      _dataRetentionDays = await _bridge.getDataRetentionDays();
      final pendingRoute = await _bridge.consumePendingRoute();
      if (pendingRoute != null && pendingRoute.isNotEmpty) {
        _pendingRoute = pendingRoute;
      }
      final captureNotice = await _bridge.consumeScreenCaptureNotice();
      if (captureNotice != null && captureNotice.isNotEmpty) {
        _screenCaptureNotice = captureNotice;
      }

      if (_updateInstallProgress?.needsInstallPermission == true) {
        final canInstall = await _bridge.canRequestPackageInstalls();
        if (canInstall && !_disposed) {
          _updateInstallProgress = null;
        }
      }

      _latestScan = latest;
      _latestCompletedScan = latestCompleted;
      _findings = List<FindingItem>.unmodifiable(_sortFindings(rawFindings));
      _permissionStatus = perms;
      _apps = List<AuditedApp>.unmodifiable(apps);
      try {
        _watchCoverage = await _bridge.getCoverage();
      } catch (_) {
        // Non-fatal if coverage is unavailable on resume.
      }
      notifyListeners();
      if (_isWatchVisible) {
        unawaited(refreshLiveWatchData());
      }
    } catch (_) {
      // Non-fatal on resume; user can manually refresh or rescan.
    }
  }

  static List<FindingItem> _sortFindings(List<FindingItem> items) {
    final copy = List<FindingItem>.from(items);
    copy.sort((a, b) {
      final sevCmp = a.severity.index.compareTo(b.severity.index);
      if (sevCmp != 0) return sevCmp;
      return a.confidence.index.compareTo(b.confidence.index);
    });
    return copy;
  }

  bool _disposed = false;

  @override
  void notifyListeners() {
    if (!_disposed) super.notifyListeners();
  }

  @override
  void dispose() {
    _disposed = true;
    _lifecycleListener?.dispose();
    _progressSub?.cancel();
    _updateProgressSub?.cancel();
    _hardwareSub?.cancel();
    super.dispose();
  }
}
