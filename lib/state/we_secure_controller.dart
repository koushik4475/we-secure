import 'dart:async';

import 'package:flutter/widgets.dart';

import '../bridge/we_secure_api.g.dart';
import '../bridge/we_secure_api.g.dart' as api show streamProgress;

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
  Future<void> openPrivacySettings();
  Future<void> trustApp(String packageName);
  Future<void> untrustApp(String packageName);
  Future<bool> openFix(String findingId);
  Future<WatchStatus> getWatchStatus();
  Future<WatchStatus> setWatch(bool enabled);
  Future<PermissionStatusSummary> getPermissionStatus();
  Future<bool> hasAcknowledgedFirstRun();
  Future<void> setFirstRunAcknowledged();
  Future<void> deleteAllData();
  Future<AppUpdateInfo> checkForUpdate(bool force);
  Future<bool> openUpdateReleasePage(String url);
  Stream<ScanProgressEvent> streamProgress();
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
  Future<void> openPrivacySettings() => _hostApi.openPrivacySettings();

  @override
  Future<void> trustApp(String packageName) => _hostApi.trustApp(packageName);

  @override
  Future<void> untrustApp(String packageName) =>
      _hostApi.untrustApp(packageName);

  @override
  Future<bool> openFix(String findingId) => _hostApi.openFix(findingId);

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
  Future<void> deleteAllData() => _hostApi.deleteAllData();

  @override
  Future<AppUpdateInfo> checkForUpdate(bool force) =>
      _hostApi.checkForUpdate(force);

  @override
  Future<bool> openUpdateReleasePage(String url) =>
      _hostApi.openUpdateReleasePage(url);

  @override
  Stream<ScanProgressEvent> streamProgress() => api.streamProgress();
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

  bool _acknowledgedFirstRun = false;
  bool _isLoading = true;
  bool _isScanning = false;
  bool _isCheckingForUpdate = false;
  bool _pendingSettingsRecheck = false;
  String? _errorMessage;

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

  bool get acknowledgedFirstRun => _acknowledgedFirstRun;
  bool get isLoading => _isLoading;
  bool get isScanning => _isScanning;
  bool get isCheckingForUpdate => _isCheckingForUpdate;
  String? get errorMessage => _errorMessage;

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

  void clearError() {
    if (_errorMessage == null) return;
    _errorMessage = null;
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

      if (_latestCompletedScan != null) {
        final rawFindings = await _bridge.getFindings(_latestCompletedScan!.id);
        if (_disposed || generation != _loadGeneration) return;
        _findings = List<FindingItem>.unmodifiable(_sortFindings(rawFindings));
      } else {
        _findings = const [];
      }
    } catch (e) {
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
  }

  Future<void> checkForUpdate({bool force = false}) async {
    if (_isCheckingForUpdate) return;
    _isCheckingForUpdate = true;
    notifyListeners();

    try {
      _updateInfo = await _bridge.checkForUpdate(force);
    } catch (e) {
      if (force) {
        _errorMessage = 'Could not check for updates: $e';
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
    } catch (e) {
      _errorMessage = 'Could not open release page: $e';
      notifyListeners();
      return false;
    }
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
      onError: (Object error) {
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
        );
        notifyListeners();
      }
    } catch (e) {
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
      _errorMessage = error;
      notifyListeners();
    }
  }

  Future<void> cancelScan() async {
    if (!_isScanning) return;
    try {
      await _bridge.cancelScan();
    } catch (e) {
      _errorMessage = 'Could not cancel scan: $e';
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
    } catch (e) {
      _errorMessage = 'Could not trust app: $e';
      notifyListeners();
    }
  }

  Future<void> untrustApp(String packageName) async {
    try {
      await _bridge.untrustApp(packageName);
      await loadAll();
    } catch (e) {
      _errorMessage = 'Could not untrust app: $e';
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
    } catch (e) {
      _errorMessage = 'Could not open settings: $e';
      notifyListeners();
      return false;
    }
  }

  Future<void> setWatch(bool enabled) async {
    try {
      _watchStatus = await _bridge.setWatch(enabled);
      notifyListeners();
    } catch (e) {
      _errorMessage = 'Could not update Live Watch: $e';
      notifyListeners();
    }
  }

  Future<void> deleteAllData() async {
    try {
      ++_loadGeneration;
      _isScanning = false;
      await _progressSub?.cancel();
      _progressSub = null;
      await _bridge.deleteAllData();
      _updateInfo = null;
      _pendingSettingsRecheck = false;
      _latestScan = null;
      _latestCompletedScan = null;
      _history = const [];
      _findings = const [];
      _apps = const [];
      _trustedApps = const [];
      _scanProgress = null;
      await loadAll();
    } catch (e) {
      _errorMessage = 'Could not delete app data: $e';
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

      _latestScan = latest;
      _latestCompletedScan = latestCompleted;
      _findings = List<FindingItem>.unmodifiable(_sortFindings(rawFindings));
      _permissionStatus = perms;
      _apps = List<AuditedApp>.unmodifiable(apps);
      notifyListeners();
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
    super.dispose();
  }
}
