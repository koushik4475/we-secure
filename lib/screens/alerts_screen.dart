import 'package:material_ui/material_ui.dart';

import '../bridge/we_secure_api.g.dart';
import '../state/we_secure_controller.dart';
import '../theme/app_theme.dart';
import 'finding_detail_screen.dart';

class AlertsScreen extends StatefulWidget {
  const AlertsScreen({super.key, required this.controller});
  final WeSecureController controller;

  @override
  State<AlertsScreen> createState() => _AlertsScreenState();
}

class _AlertsScreenState extends State<AlertsScreen> {
  String _filter = 'Open';

  @override
  Widget build(BuildContext context) {
    final findings = widget.controller.findings
        .where(
          (finding) => switch (_filter) {
            'Open' => finding.status == FindingStatus.open,
            'Acknowledged' => finding.status == FindingStatus.trusted,
            'Resolved' => finding.status == FindingStatus.resolved,
            _ => true,
          },
        )
        .toList();
    return RefreshIndicator(
      onRefresh: widget.controller.loadAll,
      child: ListView(
        padding: const EdgeInsets.all(16),
        children: [
          const Text(
            'Changes to review',
            style: TextStyle(fontSize: 20, fontWeight: FontWeight.bold),
          ),
          const SizedBox(height: 8),
          const Text(
            'Findings reflect the last completed audit. No alert proves an app is spying.',
          ),
          const SizedBox(height: 12),
          Wrap(
            spacing: 8,
            children: ['Open', 'Acknowledged', 'Resolved', 'All']
                .map(
                  (filter) => FilterChip(
                    label: Text(filter),
                    selected: _filter == filter,
                    onSelected: (_) => setState(() => _filter = filter),
                  ),
                )
                .toList(),
          ),
          if (findings.isEmpty)
            const Padding(
              padding: EdgeInsets.all(16),
              child: Text('No findings in this category.'),
            ),
          for (final finding in findings)
            Card(
              child: ListTile(
                title: Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    SeverityBadge(severity: finding.severity, compact: true),
                    const SizedBox(height: 6),
                    Text(finding.title),
                  ],
                ),
                subtitle: Text(
                  '${finding.target} • ${finding.status == FindingStatus.trusted ? 'Acknowledged' : finding.status.name}',
                ),
                trailing: const Icon(Icons.chevron_right),
                onTap: () => Navigator.of(context).push(
                  MaterialPageRoute<void>(
                    builder: (_) => FindingDetailScreen(
                      controller: widget.controller,
                      finding: finding,
                    ),
                  ),
                ),
              ),
            ),
        ],
      ),
    );
  }
}
