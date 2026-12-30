import 'package:material_ui/material_ui.dart';

import '../bridge/we_secure_api.g.dart';

@immutable
class WeSecureSemanticColors extends ThemeExtension<WeSecureSemanticColors> {
  const WeSecureSemanticColors({
    required this.healthy,
    required this.healthyContainer,
    required this.onHealthyContainer,
  });

  final Color healthy;
  final Color healthyContainer;
  final Color onHealthyContainer;

  static const WeSecureSemanticColors light = WeSecureSemanticColors(
    healthy: Color(0xFF047857),
    healthyContainer: Color(0xFFD1FAE5),
    onHealthyContainer: Color(0xFF064E3B),
  );

  static const WeSecureSemanticColors dark = WeSecureSemanticColors(
    healthy: Color(0xFF10B981),
    healthyContainer: Color(0xFF064E3B),
    onHealthyContainer: Color(0xFFA7F3D0),
  );

  static WeSecureSemanticColors of(BuildContext context) {
    final ext = Theme.of(context).extension<WeSecureSemanticColors>();
    if (ext != null) return ext;
    return Theme.of(context).brightness == Brightness.dark ? dark : light;
  }

  @override
  WeSecureSemanticColors copyWith({
    Color? healthy,
    Color? healthyContainer,
    Color? onHealthyContainer,
  }) {
    return WeSecureSemanticColors(
      healthy: healthy ?? this.healthy,
      healthyContainer: healthyContainer ?? this.healthyContainer,
      onHealthyContainer: onHealthyContainer ?? this.onHealthyContainer,
    );
  }

  @override
  WeSecureSemanticColors lerp(
    covariant ThemeExtension<WeSecureSemanticColors>? other,
    double t,
  ) {
    if (other is! WeSecureSemanticColors) return this;
    return WeSecureSemanticColors(
      healthy: Color.lerp(healthy, other.healthy, t) ?? healthy,
      healthyContainer:
          Color.lerp(healthyContainer, other.healthyContainer, t) ??
              healthyContainer,
      onHealthyContainer:
          Color.lerp(onHealthyContainer, other.onHealthyContainer, t) ??
              onHealthyContainer,
    );
  }
}

class AppTheme {
  static ThemeData light() {
    const colorScheme = ColorScheme(
      brightness: Brightness.light,
      primary: Color(0xFFB45309),
      onPrimary: Color(0xFFFFFFFF),
      primaryContainer: Color(0xFFFEF3C7),
      onPrimaryContainer: Color(0xFF78350F),
      secondary: Color(0xFF475569),
      onSecondary: Color(0xFFFFFFFF),
      secondaryContainer: Color(0xFFE2E8F0),
      onSecondaryContainer: Color(0xFF0F172A),
      tertiary: Color(0xFF0369A1),
      onTertiary: Color(0xFFFFFFFF),
      tertiaryContainer: Color(0xFFE0F2FE),
      onTertiaryContainer: Color(0xFF0C4A6E),
      error: Color(0xFFB3261E),
      onError: Color(0xFFFFFFFF),
      errorContainer: Color(0xFFFEE2E2),
      onErrorContainer: Color(0xFF7F1D1D),
      surface: Color(0xFFF4F5F7),
      surfaceContainerLow: Color(0xFFFFFFFF),
      surfaceContainer: Color(0xFFFFFFFF),
      surfaceContainerHigh: Color(0xFFEAECEF),
      surfaceContainerHighest: Color(0xFFE2E5EB),
      onSurface: Color(0xFF0D0D10),
      onSurfaceVariant: Color(0xFF475569),
      outline: Color(0xFF94A3B8),
      outlineVariant: Color(0xFFCBD5E1),
    );
    return _baseTheme(colorScheme, WeSecureSemanticColors.light);
  }

  static ThemeData dark() {
    const colorScheme = ColorScheme(
      brightness: Brightness.dark,
      primary: Color(0xFFF59E0B),
      onPrimary: Color(0xFF0D0D10),
      primaryContainer: Color(0xFF3B2809),
      onPrimaryContainer: Color(0xFFFDE68A),
      secondary: Color(0xFF94A3B8),
      onSecondary: Color(0xFF0D0D10),
      secondaryContainer: Color(0xFF22222C),
      onSecondaryContainer: Color(0xFFF1F5F9),
      tertiary: Color(0xFF38BDF8),
      onTertiary: Color(0xFF0D0D10),
      tertiaryContainer: Color(0xFF0C2D48),
      onTertiaryContainer: Color(0xFFBAE6FD),
      error: Color(0xFFF87171),
      onError: Color(0xFF0D0D10),
      errorContainer: Color(0xFF450A0A),
      onErrorContainer: Color(0xFFFECACA),
      surface: Color(0xFF0D0D10),
      surfaceContainerLow: Color(0xFF15151B),
      surfaceContainer: Color(0xFF121218),
      surfaceContainerHigh: Color(0xFF1E1E26),
      surfaceContainerHighest: Color(0xFF272732),
      onSurface: Color(0xFFF8FAFC),
      onSurfaceVariant: Color(0xFFA1A1AA),
      outline: Color(0xFF3F3F4E),
      outlineVariant: Color(0xFF2E2E3A),
    );
    return _baseTheme(colorScheme, WeSecureSemanticColors.dark);
  }

  static ThemeData _baseTheme(
    ColorScheme colorScheme,
    WeSecureSemanticColors semanticColors,
  ) {
    final isDark = colorScheme.brightness == Brightness.dark;
    final navBackground =
        isDark ? const Color(0xFF121218) : const Color(0xFFFFFFFF);
    final navIndicator =
        isDark ? const Color(0xFF3B2809) : const Color(0xFFFEF3C7);
    final navSelectedIcon =
        isDark ? const Color(0xFFFBBF24) : const Color(0xFFB45309);

    return ThemeData(
      useMaterial3: true,
      colorScheme: colorScheme,
      extensions: [semanticColors],
      scaffoldBackgroundColor: colorScheme.surface,
      appBarTheme: AppBarTheme(
        backgroundColor: colorScheme.surface,
        foregroundColor: colorScheme.onSurface,
        surfaceTintColor: Colors.transparent,
        elevation: 0,
        scrolledUnderElevation: 1,
        centerTitle: false,
      ),
      cardTheme: CardThemeData(
        elevation: 0,
        color: colorScheme.surfaceContainerLow,
        shape: RoundedRectangleBorder(
          borderRadius: BorderRadius.circular(16),
          side: BorderSide(color: colorScheme.outlineVariant, width: 1),
        ),
        margin: EdgeInsets.zero,
      ),
      navigationBarTheme: NavigationBarThemeData(
        backgroundColor: navBackground,
        surfaceTintColor: Colors.transparent,
        indicatorColor: navIndicator,
        elevation: 0,
        iconTheme: WidgetStateProperty.resolveWith((states) {
          if (states.contains(WidgetState.selected)) {
            return IconThemeData(color: navSelectedIcon);
          }
          return IconThemeData(color: colorScheme.onSurfaceVariant);
        }),
        labelTextStyle: WidgetStateProperty.resolveWith((states) {
          if (states.contains(WidgetState.selected)) {
            return TextStyle(
              color: colorScheme.onSurface,
              fontWeight: FontWeight.w600,
              fontSize: 12,
            );
          }
          return TextStyle(
            color: colorScheme.onSurfaceVariant,
            fontWeight: FontWeight.w500,
            fontSize: 12,
          );
        }),
      ),
      bannerTheme: MaterialBannerThemeData(
        backgroundColor: colorScheme.surfaceContainerHigh,
        dividerColor: colorScheme.outlineVariant,
        contentTextStyle: TextStyle(color: colorScheme.onSurface),
      ),
      chipTheme: ChipThemeData(
        backgroundColor: colorScheme.surfaceContainerHigh,
        selectedColor: colorScheme.primaryContainer,
        side: BorderSide(color: colorScheme.outlineVariant),
        shape: RoundedRectangleBorder(borderRadius: BorderRadius.circular(10)),
      ),
      switchTheme: SwitchThemeData(
        thumbColor: WidgetStateProperty.resolveWith((states) {
          if (states.contains(WidgetState.selected)) {
            return colorScheme.onPrimary;
          }
          return colorScheme.onSurfaceVariant;
        }),
        trackColor: WidgetStateProperty.resolveWith((states) {
          if (states.contains(WidgetState.selected)) {
            return colorScheme.primary;
          }
          return colorScheme.surfaceContainerHighest;
        }),
        trackOutlineColor: WidgetStateProperty.resolveWith((states) {
          if (states.contains(WidgetState.selected)) {
            return Colors.transparent;
          }
          return colorScheme.outline;
        }),
      ),
      dialogTheme: DialogThemeData(
        backgroundColor: colorScheme.surfaceContainerHigh,
        surfaceTintColor: Colors.transparent,
        shape: RoundedRectangleBorder(
          borderRadius: BorderRadius.circular(20),
          side: BorderSide(color: colorScheme.outlineVariant),
        ),
      ),
      progressIndicatorTheme: ProgressIndicatorThemeData(
        color: colorScheme.primary,
        linearTrackColor: colorScheme.surfaceContainerHighest,
        circularTrackColor: colorScheme.surfaceContainerHighest,
      ),
      dividerTheme: DividerThemeData(
        color: colorScheme.outlineVariant,
        thickness: 1,
        space: 1,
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
      return isDark ? const Color(0xFFFB923C) : const Color(0xFF9A3412);
    case Severity.medium:
      return isDark ? const Color(0xFFFDE047) : const Color(0xFF713F12);
    case Severity.low:
      return isDark ? const Color(0xFF7DD3FC) : const Color(0xFF0369A1);
  }
}

Color severityBackgroundColor(Severity severity, ColorScheme colorScheme) {
  final isDark = colorScheme.brightness == Brightness.dark;
  return severityColor(severity, colorScheme)
      .withValues(alpha: isDark ? 0.16 : 0.10);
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
