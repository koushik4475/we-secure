import 'package:material_ui/material_ui.dart';

import '../state/we_secure_controller.dart';

class ScanProgressScreen extends StatelessWidget {
  const ScanProgressScreen({super.key, required this.controller});

  final WeSecureController controller;

  @override
  Widget build(BuildContext context) {
    final theme = Theme.of(context);
    final colorScheme = theme.colorScheme;
    final progress = controller.scanProgress;
    final value = (progress?.progress ?? 0.0).clamp(0.0, 1.0);
    final percent = (value * 100).round();
    final hasCounts = progress != null && progress.totalCount > 0;

    return PopScope(
      canPop: false,
      onPopInvokedWithResult: (didPop, _) {
        if (!didPop) {
          controller.cancelScan();
        }
      },
      child: Scaffold(
        appBar: AppBar(
          title: const Text('Scanning Device'),
          automaticallyImplyLeading: false,
        ),
        body: SafeArea(
          child: LayoutBuilder(
            builder: (context, constraints) => SingleChildScrollView(
              child: ConstrainedBox(
                constraints: BoxConstraints(minHeight: constraints.maxHeight),
                child: Padding(
                  padding: const EdgeInsets.all(24),
                  child: Column(
                    mainAxisAlignment: MainAxisAlignment.center,
                    crossAxisAlignment: CrossAxisAlignment.stretch,
                    children: [
                      Icon(
                        Icons.security_rounded,
                        size: 56,
                        color: colorScheme.primary,
                      ),
                      const SizedBox(height: 24),
                      Text(
                        progress?.step.isNotEmpty == true
                            ? progress!.step
                            : 'Running audit checks...',
                        textAlign: TextAlign.center,
                        style: theme.textTheme.titleLarge?.copyWith(
                          fontWeight: FontWeight.w600,
                        ),
                      ),
                      const SizedBox(height: 8),
                      Text(
                        progress?.currentLabel.isNotEmpty == true
                            ? progress!.currentLabel
                            : 'Initializing...',
                        textAlign: TextAlign.center,
                        style: theme.textTheme.bodyMedium?.copyWith(
                          color: colorScheme.onSurfaceVariant,
                        ),
                      ),
                      if (hasCounts) ...[
                        const SizedBox(height: 8),
                        Text(
                          '${progress.processedCount} / ${progress.totalCount} items checked',
                          textAlign: TextAlign.center,
                          style: theme.textTheme.bodySmall?.copyWith(
                            color: colorScheme.onSurfaceVariant,
                          ),
                        ),
                      ],
                      const SizedBox(height: 24),
                      Semantics(
                        label: 'Scan progress $percent percent',
                        child: ClipRRect(
                          borderRadius: BorderRadius.circular(8),
                          child: LinearProgressIndicator(
                            value: value > 0 ? value : null,
                            minHeight: 10,
                          ),
                        ),
                      ),
                      const SizedBox(height: 10),
                      Text(
                        '$percent%',
                        textAlign: TextAlign.center,
                        style: theme.textTheme.labelLarge?.copyWith(
                          color: colorScheme.primary,
                          fontWeight: FontWeight.w600,
                        ),
                      ),
                      const SizedBox(height: 36),
                      Semantics(
                        button: true,
                        label: 'Cancel ongoing scan',
                        child: OutlinedButton.icon(
                          onPressed: controller.cancelScan,
                          icon: const Icon(Icons.close_rounded),
                          label: const Text('Cancel'),
                        ),
                      ),
                    ],
                  ),
                ),
              ),
            ),
          ),
        ),
      ),
    );
  }
}
