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
  });

  String scanId;
  String step;
  double progress;
  String currentLabel;
  bool done;
  String? error;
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
    this.scheduled,
    this.running,
    this.canNotify,
    this.lastSuccessMs,
    this.lastError,
  });

  bool enabled;
  bool supportedInBuild;
  String statusText;
  bool? scheduled;
  bool? running;
  bool? canNotify;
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
  void openPrivacySettings();

  @async
  void trustApp(String packageName);

  @async
  void untrustApp(String packageName);

  @async
  bool openFix(String findingId);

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
  void deleteAllData();

  @async
  AppUpdateInfo checkForUpdate(bool force);

  @async
  bool openUpdateReleasePage(String url);
}

@EventChannelApi()
abstract class WeSecureScanEvents {
  ScanProgressEvent streamProgress();
}
