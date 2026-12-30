import 'package:pigeon/pigeon.dart';

@ConfigurePigeon(
  PigeonOptions(
    dartPackageName: 'we_secure',
    dartOut: 'lib/bridge/we_secure_api.g.dart',
    dartOptions: DartOptions(),
    kotlinOut:
        'android/app/src/main/kotlin/com/koushik4475/we_secure/WeSecureApi.g.kt',
    kotlinOptions: KotlinOptions(package: 'com.koushik4475.we_secure'),
  ),
)
enum ScanType {
  quick,
  complete,
}

enum Severity {
  critical,
  high,
  medium,
  low,
}

enum Confidence {
  confirmed,
  likely,
  possible,
}

enum FindingStatus {
  open,
  trusted,
  resolved,
}

enum WatchStatusCode {
  available,
  denied,
  unsupported,
  delayed,
  partial,
  paused,
  error,
}

enum WatchClassification {
  unknown,
  history,
  review,
}

enum WatchReviewAction {
  markExpected,
  dismiss,
  reset,
}

enum WatchReviewState {
  pending,
  expectedMuted,
  dismissed,
}

class ScanSummary {
  ScanSummary({
    required this.id,
    required this.type,
    required this.startedAtMs,
    this.finishedAtMs,
    required this.status,
    required this.skippedChecks,
    required this.criticalCount,
    required this.highCount,
    required this.mediumCount,
    required this.lowCount,
  });

  String id;
  ScanType type;
  int startedAtMs;
  int? finishedAtMs;
  String status;
  List<String> skippedChecks;
  int criticalCount;
  int highCount;
  int mediumCount;
  int lowCount;
}

class ScanProgressEvent {
  ScanProgressEvent({
    required this.scanId,
    required this.step,
    required this.progress,
    required this.currentLabel,
    required this.done,
    this.error,
    this.processedCount = 0,
    this.totalCount = 0,
  });

  String scanId;
  String step;
  double progress;
  String currentLabel;
  bool done;
  String? error;
  int processedCount;
  int totalCount;
}

class FindingItem {
  FindingItem({
    required this.id,
    required this.scanId,
    required this.target,
    this.packageName,
    required this.ruleId,
    required this.severity,
    required this.confidence,
    required this.title,
    required this.evidence,
    this.fixAction,
    required this.hasFixAction,
    required this.canTrust,
    required this.status,
    this.observedAtMs,
    this.manualFixSteps,
  });

  String id;
  String scanId;
  String target;
  String? packageName;
  String ruleId;
  Severity severity;
  Confidence confidence;
  String title;
  String evidence;
  String? fixAction;
  bool hasFixAction;
  bool canTrust;
  FindingStatus status;
  int? observedAtMs;
  String? manualFixSteps;
}

class AuditedApp {
  AuditedApp({
    required this.packageName,
    required this.label,
    required this.certificateHash,
    required this.versionCode,
    required this.versionName,
    this.installSource,
    required this.isKnownStore,
    required this.isSystem,
    required this.hasLauncher,
    required this.hasAccessibility,
    required this.hasNotificationAccess,
    required this.isDeviceAdmin,
    required this.hasOverlay,
    required this.hasAllFiles,
    required this.hasCamera,
    required this.hasMic,
    required this.hasLocation,
    required this.hasBackgroundLocation,
    required this.hasMediaAccess,
    required this.hasSmsAccess,
    required this.isTrusted,
    required this.updatedAtMs,
    this.evidence,
    this.firstInstalledAtMs,
    this.signerHashes,
  });

  String packageName;
  String label;
  String certificateHash;
  int versionCode;
  String versionName;
  String? installSource;
  bool isKnownStore;
  bool isSystem;
  bool hasLauncher;
  bool hasAccessibility;
  bool hasNotificationAccess;
  bool isDeviceAdmin;
  bool hasOverlay;
  bool hasAllFiles;
  bool hasCamera;
  bool hasMic;
  bool hasLocation;
  bool hasBackgroundLocation;
  bool hasMediaAccess;
  bool hasSmsAccess;
  bool isTrusted;
  int updatedAtMs;
  Map<String, String>? evidence;
  int? firstInstalledAtMs;
  List<String>? signerHashes;
}

class TrustedApp {
  TrustedApp({
    required this.packageName,
    required this.label,
    required this.certificateHash,
    required this.permissions,
    required this.trustedAtMs,
  });

  String packageName;
  String label;
  String certificateHash;
  List<String> permissions;
  int trustedAtMs;
}

class WatchStatus {
  WatchStatus({
    required this.enabled,
    required this.supportedInBuild,
    required this.statusText,
    required this.scheduled,
    required this.running,
    required this.canNotify,
    this.lastSuccessMs,
    this.lastError,
  });

  bool enabled;
  bool supportedInBuild;
  String statusText;
  bool scheduled;
  bool running;
  bool canNotify;
  int? lastSuccessMs;
  String? lastError;
}

class PermissionStatusSummary {
  PermissionStatusSummary({
    required this.queryAllPackagesGranted,
    required this.notificationsGranted,
    required this.usageAccessGranted,
    required this.allFilesAccessGranted,
  });

  bool queryAllPackagesGranted;
  bool notificationsGranted;
  bool usageAccessGranted;
  bool allFilesAccessGranted;
}

class AppUpdateInfo {
  AppUpdateInfo({
    required this.currentVersion,
    this.latestVersion,
    required this.updateAvailable,
    this.releaseUrl,
    this.downloadUrl,
    this.sha256Url,
    required this.checkedAtMs,
    this.error,
  });

  String currentVersion;
  String? latestVersion;
  bool updateAvailable;
  String? releaseUrl;
  String? downloadUrl;
  String? sha256Url;
  int checkedAtMs;
  String? error;
}

class UpdateInstallProgress {
  UpdateInstallProgress({
    required this.stage,
    required this.progress,
    required this.message,
    required this.done,
    this.needsInstallPermission = false,
    this.error,
  });

  String stage;
  double progress;
  String message;
  bool done;
  bool needsInstallPermission;
  String? error;
}

class RecheckResult {
  RecheckResult({
    required this.findingId,
    required this.state,
    required this.message,
    this.updatedFinding,
  });

  String findingId;
  /// One of: 'resolved', 'still_enabled', 'unable_to_verify', 'app_removed'
  String state;
  String message;
  FindingItem? updatedFinding;
}

class WatchCoverage {
  WatchCoverage({
    required this.usageAccessGranted,
    required this.notificationsGranted,
    required this.queryAllPackagesGranted,
    required this.allFilesAccessGranted,
    required this.cameraSignalSupported,
    required this.micSignalSupported,
    required this.usbSignalSupported,
    required this.networkStatsSupported,
    required this.visibleWatchRunning,
    required this.backgroundSummariesEnabled,
    this.lastRefreshMs,
    required this.activeSensorsCount,
    required this.cameraState,
    required this.status,
    required this.source,
    required this.profileScope,
    required this.observedAtMs,
    this.gapReason,
    required this.gaps,
  });

  bool usageAccessGranted;
  bool notificationsGranted;
  bool queryAllPackagesGranted;
  bool allFilesAccessGranted;
  bool cameraSignalSupported;
  bool micSignalSupported;
  bool usbSignalSupported;
  bool networkStatsSupported;
  bool visibleWatchRunning;
  bool backgroundSummariesEnabled;
  int? lastRefreshMs;
  int activeSensorsCount;
  String cameraState;
  WatchStatusCode status;
  String source;
  String profileScope;
  int observedAtMs;
  String? gapReason;
  List<String> gaps;
}

class WatchActivityItem {
  WatchActivityItem({
    required this.id,
    required this.observedAtMs,
    this.eventStartMs,
    this.eventEndMs,
    required this.category,
    this.packageName,
    this.appLabel,
    required this.profileScope,
    required this.source,
    required this.signalType,
    required this.summary,
    required this.classification,
    required this.reviewState,
    this.bytes,
    this.baselineMedianBytes,
    this.sampleCount,
    required this.status,
    this.gapReason,
    this.reviewedAtMs,
  });

  String id;
  int observedAtMs;
  int? eventStartMs;
  int? eventEndMs;
  /// One of: 'activity', 'service', 'hardware', 'file', 'traffic'
  String category;
  String? packageName;
  String? appLabel;
  String profileScope;
  String source;
  String signalType;
  String summary;
  WatchClassification classification;
  WatchReviewState reviewState;
  int? bytes;
  int? baselineMedianBytes;
  int? sampleCount;
  WatchStatusCode status;
  String? gapReason;
  int? reviewedAtMs;
}

class WatchActivityPage {
  WatchActivityPage({
    required this.items,
    this.nextCursorMs,
    required this.hasMore,
    required this.totalCount,
    required this.status,
    required this.source,
    required this.profileScope,
    required this.observedAtMs,
    this.gapReason,
  });

  List<WatchActivityItem> items;
  int? nextCursorMs;
  bool hasMore;
  int totalCount;
  WatchStatusCode status;
  String source;
  String profileScope;
  int observedAtMs;
  String? gapReason;
}

class WatchTrafficAppSummary {
  WatchTrafficAppSummary({
    required this.packageName,
    required this.appLabel,
    required this.profileScope,
    required this.networkType,
    required this.txBytes,
    required this.rxBytes,
    required this.medianBytes,
    required this.sampleCount,
    required this.classification,
    required this.reviewState,
    required this.windowStartMs,
    required this.windowEndMs,
    required this.observedAtMs,
    required this.source,
    required this.status,
    this.gapReason,
    required this.explanation,
  });

  String packageName;
  String appLabel;
  String profileScope;
  String networkType;
  int txBytes;
  int rxBytes;
  int medianBytes;
  int sampleCount;
  WatchClassification classification;
  WatchReviewState reviewState;
  int windowStartMs;
  int windowEndMs;
  int observedAtMs;
  String source;
  WatchStatusCode status;
  String? gapReason;
  String explanation;
}

class WatchTrafficSummary {
  WatchTrafficSummary({
    required this.windowDays,
    required this.windowStartMs,
    required this.windowEndMs,
    required this.totalTxBytes,
    required this.totalRxBytes,
    required this.reviewCount,
    required this.apps,
    required this.missingIntervals,
    required this.status,
    required this.source,
    required this.profileScope,
    required this.observedAtMs,
    this.gapReason,
  });

  int windowDays;
  int windowStartMs;
  int windowEndMs;
  int totalTxBytes;
  int totalRxBytes;
  int reviewCount;
  List<WatchTrafficAppSummary> apps;
  List<String> missingIntervals;
  WatchStatusCode status;
  String source;
  String profileScope;
  int observedAtMs;
  String? gapReason;
}

class HardwareChangeEvent {
  HardwareChangeEvent({
    required this.timestampMs,
    required this.sensorType,
    required this.coarseType,
    required this.direction,
    required this.connected,
    required this.isInitialInventory,
    required this.source,
    required this.profileScope,
    required this.observedAtMs,
    required this.status,
    this.gapReason,
    this.details,
  });

  int timestampMs;
  /// One of: 'usb', 'audio', 'camera'
  String sensorType;
  String coarseType;
  /// One of: 'input', 'output', 'input_output', 'unknown'
  String direction;
  bool connected;
  bool isInitialInventory;
  String source;
  String profileScope;
  int observedAtMs;
  WatchStatusCode status;
  String? gapReason;
  String? details;
}

@HostApi()
abstract class WeSecureHostApi {
  @async
  String startScan(ScanType type);

  @async
  void cancelScan();

  @async
  ScanSummary? getLatestScan();

  @async
  ScanSummary? getLatestCompletedScan();

  @async
  List<ScanSummary> getScanHistory();

  @async
  List<FindingItem> getFindings(String? scanId);

  @async
  List<AuditedApp> getApps();

  @async
  List<TrustedApp> getTrustedApps();

  @async
  void acknowledgeFinding(String findingId);

  @async
  void acknowledgeFindingForHours(String findingId, int durationHours);

  @async
  void unacknowledgeFinding(String findingId);

  @async
  void trustApp(String packageName);

  @async
  void untrustApp(String packageName);

  @async
  void openPrivacySettings();

  @async
  bool openFix(String findingId);

  @async
  RecheckResult recheckFinding(String findingId);

  @async
  WatchStatus getWatchStatus();

  @async
  WatchStatus setWatch(bool enabled);

  @async
  PermissionStatusSummary getPermissionStatus();

  @async
  bool hasAcknowledgedFirstRun();

  @async
  void setFirstRunAcknowledged();

  @async
  bool getScreenShieldEnabled();

  @async
  void setScreenShieldEnabled(bool enabled);

  @async
  bool getDiscreetNotificationsEnabled();

  @async
  void setDiscreetNotificationsEnabled(bool enabled);

  @async
  int getDataRetentionDays();

  @async
  void setDataRetentionDays(int days);

  @async
  void deleteAllData();

  @async
  AppUpdateInfo checkForUpdate(bool force);

  @async
  bool openUpdateReleasePage(String url);

  @async
  void startOneTapUpdate(String downloadUrl, String sha256Url, String latestTag);

  @async
  void cancelOneTapUpdate();

  @async
  bool canRequestPackageInstalls();

  @async
  void openInstallUnknownAppsSettings();

  @async
  WatchCoverage getCoverage();

  @async
  WatchActivityPage getActivityPage(
    int? beforeMs,
    int limit,
    String? categoryFilter,
    WatchClassification? classificationFilter,
    String? packageNameFilter,
  );

  @async
  WatchTrafficSummary getTrafficSummary(int windowDays);

  @async
  WatchCoverage startVisibleWatch();

  @async
  WatchCoverage stopVisibleWatch();

  @async
  void reviewWatchTraffic(
    String packageName,
    String networkType,
    WatchReviewAction action,
  );

  @async
  void deleteWatchHistory();

  @async
  bool setBackgroundWatchSummaries(bool enabled);

  @async
  bool openUsageAccessSettings();

  @async
  bool openPrivacyDashboard();

  @async
  bool openAppDataUsage(String packageName);

  @async
  String? consumePendingRoute();

  @async
  String? consumeScreenCaptureNotice();
}

@EventChannelApi()
abstract class WeSecureScanEvents {
  ScanProgressEvent streamProgress();
  UpdateInstallProgress streamUpdateProgress();
  HardwareChangeEvent streamHardwareChanges();
}
