import 'package:material_ui/material_ui.dart';

import '../bridge/we_secure_api.g.dart';

class AppTheme {
  static const Color _seedColor = Color(0xFF0F4C5C);

  static ThemeData light() {
    final colorScheme = ColorScheme.fromSeed(
      seedColor: _seedColor,
      brightness: Brightness.light,
      surface: const Color(0xFFF6F8FA),
    );
    return _baseTheme(colorScheme);
  }

  static ThemeData dark() {
    final colorScheme = ColorScheme.fromSeed(
      seedColor: _seedColor,
      brightness: Brightness.dark,
      surface: const Color(0xFF0F1417),
    );
    return _baseTheme(colorScheme);
  }

  static ThemeData _baseTheme(ColorScheme colorScheme) {
    return ThemeData(
      useMaterial3: true,
      colorScheme: colorScheme,
      scaffoldBackgroundColor: colorScheme.surface,
      appBarTheme: AppBarTheme(
        backgroundColor: colorScheme.surface,
        foregroundColor: colorScheme.onSurface,
        elevation: 0,
        scrolledUnderElevation: 1,
        centerTitle: false,
      ),
      cardTheme: CardThemeData(
        elevation: 0,
        color: colorScheme.surfaceContainerLow,
        shape: RoundedRectangleBorder(
          borderRadius: BorderRadius.circular(16),
          side: BorderSide(
            color: colorScheme.outlineVariant.withValues(alpha: 0.6),
          ),
        ),
        margin: EdgeInsets.zero,
      ),
      chipTheme: ChipThemeData(
        shape: RoundedRectangleBorder(
          borderRadius: BorderRadius.circular(10),
        ),
      ),
      filledButtonTheme: FilledButtonThemeData(
        style: FilledButton.styleFrom(
          padding: const EdgeInsets.symmetric(horizontal: 20, vertical: 14),
          shape: RoundedRectangleBorder(
            borderRadius: BorderRadius.circular(12),
          ),
        ),
      ),
      outlinedButtonTheme: OutlinedButtonThemeData(
        style: OutlinedButton.styleFrom(
          padding: const EdgeInsets.symmetric(horizontal: 20, vertical: 14),
          shape: RoundedRectangleBorder(
            borderRadius: BorderRadius.circular(12),
          ),
        ),
      ),
    );
  }
}

String severityLabel(Severity severity) {
  switch (severity) {
    case Severity.critical:
      return 'Critical';
    case Severity.high:
      return 'High';
    case Severity.medium:
      return 'Medium';
    case Severity.low:
      return 'Low';
  }
}

IconData severityIcon(Severity severity) {
  switch (severity) {
    case Severity.critical:
      return Icons.gpp_bad_rounded;
    case Severity.high:
      return Icons.warning_amber_rounded;
    case Severity.medium:
      return Icons.error_outline_rounded;
    case Severity.low:
      return Icons.info_outline_rounded;
  }
}

Color severityColor(Severity severity, ColorScheme colorScheme) {
  final isDark = colorScheme.brightness == Brightness.dark;
  switch (severity) {
    case Severity.critical:
      return isDark ? const Color(0xFFFF8A80) : const Color(0xFFB3261E);
    case Severity.high:
      return isDark ? const Color(0xFFFFB74D) : const Color(0xFFB45309);
    case Severity.medium:
      return isDark ? const Color(0xFFFCD34D) : const Color(0xFF92400E);
    case Severity.low:
      return isDark ? const Color(0xFF7DD3FC) : const Color(0xFF0369A1);
  }
}

Color severityBackgroundColor(Severity severity, ColorScheme colorScheme) {
  return severityColor(severity, colorScheme).withValues(alpha: 0.14);
}

String confidenceLabel(Confidence confidence) {
  switch (confidence) {
    case Confidence.confirmed:
      return 'Confirmed';
    case Confidence.likely:
      return 'Likely';
    case Confidence.possible:
      return 'Possible';
  }
}

IconData confidenceIcon(Confidence confidence) {
  switch (confidence) {
    case Confidence.confirmed:
      return Icons.verified_outlined;
    case Confidence.likely:
      return Icons.help_outline_rounded;
    case Confidence.possible:
      return Icons.radar_rounded;
  }
}

/// Accessible severity pill that always pairs an icon with a text label.
class SeverityBadge extends StatelessWidget {
  const SeverityBadge({
    super.key,
    required this.severity,
    this.compact = false,
  });

  final Severity severity;
  final bool compact;

  @override
  Widget build(BuildContext context) {
    final colorScheme = Theme.of(context).colorScheme;
    final fg = severityColor(severity, colorScheme);
    final bg = severityBackgroundColor(severity, colorScheme);
    final label = severityLabel(severity);

    return Semantics(
      label: 'Severity: $label',
      child: Container(
        padding: EdgeInsets.symmetric(
          horizontal: compact ? 8 : 10,
          vertical: compact ? 4 : 6,
        ),
        decoration: BoxDecoration(
          color: bg,
          borderRadius: BorderRadius.circular(8),
          border: Border.all(color: fg.withValues(alpha: 0.35)),
        ),
        child: Row(
          mainAxisSize: MainAxisSize.min,
          children: [
            Icon(severityIcon(severity), size: compact ? 14 : 16, color: fg),
            const SizedBox(width: 5),
            Text(
              label,
              style: TextStyle(
                color: fg,
                fontWeight: FontWeight.w600,
                fontSize: compact ? 12 : 13,
              ),
            ),
          ],
        ),
      ),
    );
  }
}

/// Accessible confidence pill (`Confirmed`, `Likely`, `Possible`).
class ConfidenceBadge extends StatelessWidget {
  const ConfidenceBadge({
    super.key,
    required this.confidence,
    this.compact = false,
  });

  final Confidence confidence;
  final bool compact;

  @override
  Widget build(BuildContext context) {
    final colorScheme = Theme.of(context).colorScheme;
    final label = confidenceLabel(confidence);

    return Semantics(
      label: 'Confidence: $label',
      child: Container(
        padding: EdgeInsets.symmetric(
          horizontal: compact ? 8 : 10,
          vertical: compact ? 4 : 6,
        ),
        decoration: BoxDecoration(
          color: colorScheme.secondaryContainer.withValues(alpha: 0.65),
          borderRadius: BorderRadius.circular(8),
        ),
        child: Row(
          mainAxisSize: MainAxisSize.min,
          children: [
            Icon(
              confidenceIcon(confidence),
              size: compact ? 14 : 16,
              color: colorScheme.onSecondaryContainer,
            ),
            const SizedBox(width: 5),
            Text(
              label,
              style: TextStyle(
                color: colorScheme.onSecondaryContainer,
                fontWeight: FontWeight.w600,
                fontSize: compact ? 12 : 13,
              ),
            ),
          ],
        ),
      ),
    );
  }
}
