import 'package:material_ui/material_ui.dart';

import '../bridge/we_secure_api.g.dart';
import '../state/we_secure_controller.dart';

enum AppFilter {
  all('All'),
  accessibility('Accessibility'),
  notifications('Notifications'),
  admin('Admin'),
  overlay('Overlay'),
  allFiles('All-Files'),
  cameraMicLocation('Camera/Mic/Location'),
  mediaFiles('Media/Files'),
  smsOtp('SMS (OTP risk)'),
  unknownSource('Other/unknown installer'),
  system('System');

  const AppFilter(this.label);
  final String label;
}

class AppsScreen extends StatefulWidget {
  const AppsScreen({super.key, required this.controller});

  final WeSecureController controller;

  @override
  State<AppsScreen> createState() => _AppsScreenState();
}

class _AppsScreenState extends State<AppsScreen> {
  AppFilter _selectedFilter = AppFilter.all;
  String _query = '';

  List<AuditedApp> _filterApps(List<AuditedApp> apps) {
    switch (_selectedFilter) {
      case AppFilter.all:
        return apps;
      case AppFilter.accessibility:
        return apps.where((a) => a.hasAccessibility).toList();
      case AppFilter.notifications:
        return apps.where((a) => a.hasNotificationAccess).toList();
      case AppFilter.admin:
        return apps.where((a) => a.isDeviceAdmin).toList();
      case AppFilter.overlay:
        return apps.where((a) => a.hasOverlay).toList();
      case AppFilter.allFiles:
        return apps.where((a) => a.hasAllFiles).toList();
      case AppFilter.cameraMicLocation:
        return apps
            .where(
              (a) =>
                  a.hasCamera ||
                  a.hasMic ||
                  a.hasLocation ||
                  a.hasBackgroundLocation,
            )
            .toList();
      case AppFilter.mediaFiles:
        return apps.where((a) => a.hasMediaAccess || a.hasAllFiles).toList();
      case AppFilter.smsOtp:
        return apps.where((a) => a.hasSmsAccess).toList();
      case AppFilter.unknownSource:
        return apps.where((a) => !a.isKnownStore && !a.isSystem).toList();
      case AppFilter.system:
        return apps.where((a) => a.isSystem).toList();
    }
  }

  @override
  Widget build(BuildContext context) {
    final theme = Theme.of(context);
    final colorScheme = theme.colorScheme;
    final filtered = _filterApps(widget.controller.apps)
        .where(
          (app) =>
              app.label.toLowerCase().contains(_query) ||
              app.packageName.toLowerCase().contains(_query),
        )
        .toList();

    return Column(
      children: [
        Padding(
          padding: const EdgeInsets.fromLTRB(16, 12, 16, 0),
          child: TextField(
            decoration: const InputDecoration(
              labelText: 'Search audited apps',
              prefixIcon: Icon(Icons.search),
            ),
            onChanged: (value) =>
                setState(() => _query = value.trim().toLowerCase()),
          ),
        ),
        SingleChildScrollView(
          scrollDirection: Axis.horizontal,
          padding: const EdgeInsets.fromLTRB(16, 12, 16, 8),
          child: Row(
            children: AppFilter.values.map((filter) {
              final selected = _selectedFilter == filter;
              return Padding(
                padding: const EdgeInsets.only(right: 8),
                child: Semantics(
                  button: true,
                  selected: selected,
                  label: 'Filter apps by ${filter.label}',
                  child: FilterChip(
                    label: Text(filter.label),
                    selected: selected,
                    onSelected: (_) {
                      setState(() => _selectedFilter = filter);
                    },
                  ),
                ),
              );
            }).toList(),
          ),
        ),
        Expanded(
          child: filtered.isEmpty
              ? Center(
                  child: Padding(
                    padding: const EdgeInsets.all(24),
                    child: Text(
                      widget.controller.apps.isEmpty
                          ? 'No audited apps yet. Run a scan from Home.'
                          : 'No apps match the "${_selectedFilter.label}" filter.',
                      textAlign: TextAlign.center,
                      style: theme.textTheme.bodyMedium?.copyWith(
                        color: colorScheme.onSurfaceVariant,
                      ),
                    ),
                  ),
                )
              : RefreshIndicator(
                  onRefresh: widget.controller.loadAll,
                  child: ListView.separated(
                    padding: const EdgeInsets.all(16),
                    itemCount: filtered.length,
                    separatorBuilder: (_, _) => const SizedBox(height: 10),
                    itemBuilder: (context, index) {
                      final app = filtered[index];
                      return _AppCard(app: app);
                    },
                  ),
                ),
        ),
      ],
    );
  }
}

class _AppCard extends StatelessWidget {
  const _AppCard({required this.app});

  final AuditedApp app;

  @override
  Widget build(BuildContext context) {
    final theme = Theme.of(context);
    final colorScheme = theme.colorScheme;

    final tags = <String>[
      if (app.isSystem) 'System',
      if (!app.isKnownStore && !app.isSystem) 'Other/unknown installer',
    ];

    return Card(
      child: Padding(
        padding: const EdgeInsets.all(16),
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            Row(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                Expanded(
                  child: Column(
                    crossAxisAlignment: CrossAxisAlignment.start,
                    children: [
                      Text(
                        app.label,
                        style: theme.textTheme.titleMedium?.copyWith(
                          fontWeight: FontWeight.w600,
                        ),
                      ),
                      const SizedBox(height: 2),
                      Text(
                        '${app.packageName} • v${app.versionName}',
                        style: theme.textTheme.bodySmall?.copyWith(
                          color: colorScheme.onSurfaceVariant,
                        ),
                      ),
                      const SizedBox(height: 2),
                      Text(
                        app.isSystem
                            ? 'System app'
                            : (app.installSource ?? 'Unknown install source'),
                        style: theme.textTheme.bodySmall?.copyWith(
                          color: colorScheme.onSurfaceVariant,
                        ),
                      ),
                    ],
                  ),
                ),
              ],
            ),
            if (tags.isNotEmpty) ...[
              const SizedBox(height: 10),
              Wrap(
                spacing: 6,
                runSpacing: 6,
                children: tags
                    .map(
                      (tag) => Container(
                        padding: const EdgeInsets.symmetric(
                          horizontal: 8,
                          vertical: 4,
                        ),
                        decoration: BoxDecoration(
                          color: colorScheme.secondaryContainer.withValues(
                            alpha: 0.65,
                          ),
                          borderRadius: BorderRadius.circular(8),
                        ),
                        child: Text(
                          tag,
                          style: theme.textTheme.labelSmall?.copyWith(
                            color: colorScheme.onSecondaryContainer,
                            fontWeight: FontWeight.w600,
                          ),
                        ),
                      ),
                    )
                    .toList(),
              ),
            ],
            const SizedBox(height: 8),
            Text(
              'Profile: current accessible profile • Last checked: ${DateTime.fromMillisecondsSinceEpoch(app.updatedAtMs).toLocal()}',
              style: theme.textTheme.bodySmall,
            ),
            Text(
              'Signer SHA-256: ${app.certificateHash.isEmpty ? 'Unknown' : app.certificateHash}',
              style: theme.textTheme.bodySmall,
            ),
            if (app.evidence?.isNotEmpty == true)
              for (final entry in app.evidence!.entries)
                Text(
                  '${entry.key}: ${entry.value}',
                  style: theme.textTheme.bodySmall,
                )
            else
              Text(
                'Permission grants and special access were not verified for this app.',
                style: theme.textTheme.bodySmall,
              ),
          ],
        ),
      ),
    );
  }
}
