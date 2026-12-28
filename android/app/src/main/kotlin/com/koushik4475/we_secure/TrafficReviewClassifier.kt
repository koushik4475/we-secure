package com.koushik4475.we_secure

data class TrafficClassificationInput(
    val allowed: Boolean,
    val complete: Boolean,
    val sameIdentity: Boolean,
    val unique: Boolean,
    val validWindow: Boolean,
    val bytes: Long,
    val samples: Int,
    val median: Long
)

/**
 * Pure traffic review classifier matching `scripts/live_watch_pressure.cjs` 1:1.
 * Changes to hardware, file grants, service events, or camera state must NEVER
 * raise the classification.
 */
object TrafficReviewClassifier {
    const val MIB: Long = 1024L * 1024L
    const val MIN_SAMPLES: Int = 7
    const val MIN_REVIEW_BYTES: Long = 50L * MIB
    const val MEDIAN_MULTIPLIER: Long = 5L

    fun classify(input: TrafficClassificationInput): WatchClassification {
        if (!input.allowed ||
            !input.complete ||
            !input.sameIdentity ||
            !input.unique ||
            !input.validWindow ||
            input.bytes < 0L ||
            input.median < 0L
        ) {
            return WatchClassification.UNKNOWN
        }
        val exceedsMedianThreshold =
            input.median <= Long.MAX_VALUE / MEDIAN_MULTIPLIER &&
                input.bytes >= MEDIAN_MULTIPLIER * input.median
        if (input.samples < MIN_SAMPLES ||
            input.bytes < MIN_REVIEW_BYTES ||
            !exceedsMedianThreshold
        ) {
            return WatchClassification.HISTORY
        }
        return WatchClassification.REVIEW
    }
}
