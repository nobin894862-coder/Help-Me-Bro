package com.example.core.agent

import com.example.core.safety.SecretRedactor

enum class SignalDirection(val labelBn: String) {
    UP("UP (CALL)"),
    DOWN("DOWN (PUT)"),
    NONE("সিগন্যাল নেই"),
    CONFLICT("অস্পষ্ট (UP ও DOWN একসাথে)")
}

enum class PairScanState(val labelBn: String) {
    IDLE("অপেক্ষমান"),
    SCANNING("স্ক্যান চলছে..."),
    NO_SIGNAL_SKIPPED("সিগন্যাল নেই • স্কিপ"),
    SIGNAL_UP("UP সিগন্যাল!"),
    SIGNAL_DOWN("DOWN সিগন্যাল!"),
    CONFLICT_HALT("অস্পষ্ট — থেমে আছে")
}

data class PairScanStatus(
    val pair: String,
    val state: PairScanState = PairScanState.IDLE,
    val scansCount: Int = 0,
    val skippedCount: Int = 0,
    val lastPrice: String = "",
    val lastUpdatedMs: Long = 0L
)

data class ParsedSignal(
    val direction: SignalDirection,
    val pair: String,
    val entryPrice: String,
    val certainty: CertaintyLevel,
    val reasonBn: String,
    val questionBn: String? = null,
    val isSimulated: Boolean = false,
    val timestamp: Long = System.currentTimeMillis()
)

/**
 * Phase 2 ACTIVE Sub-Agent: Analysis Module.
 * Parses ApexPulse Accessibility snapshots for UP/DOWN signals, extracts pair & entry price,
 * skips no-signal pairs immediately without waiting, and halts/asks when signals conflict.
 */
class AnalysisModule : SubAgent {

    override val info = SubAgentInfo(
        id = "analysis_module",
        nameBn = "অ্যানালাইসিস মডিউল",
        descriptionBn = "ApexPulse সিগন্যাল (UP/DOWN) শনাক্ত করা, সিগন্যাল না থাকলে সাথে সাথে পরের পেয়ারে স্কিপ করা ও সব পেয়ার ঘুরে স্ক্যান করা।",
        status = ModuleStatus.ACTIVE,
        isPrimaryPhase1 = false
    )

    override suspend fun onStart() = Unit
    override suspend fun onStop() = Unit

    private val upRegex = Regex("(?i)\\b(UP|CALL|BUY|STRONG\\s+BUY|HIGHER)\\b|উপর")
    private val downRegex = Regex("(?i)\\b(DOWN|PUT|SELL|STRONG\\s+SELL|LOWER)\\b|নিচে")
    private val noSignalRegex = Regex("(?i)\\b(no\\s+signal|wait|scanning|neutral|hold|searching)\\b|সিগন্যাল\\s*নেই|অপেক্ষা")
    private val pairRegex = Regex("\\b([A-Z]{3}/[A-Z]{3}(?:\\s*\\(OTC\\))?)\\b")
    private val priceRegex = Regex("\\b(\\d{1,5}\\.\\d{2,6})\\b")

    fun pickNextPair(pairs: List<String>, currentIndex: Int): Pair<Int, String> {
        if (pairs.isEmpty()) return 0 to "EUR/USD (OTC)"
        val nextIdx = (currentIndex + 1) % pairs.size
        return nextIdx to pairs[nextIdx]
    }

    /**
     * Parses a ScreenSnapshot from ApexPulse (real Accessibility or Simulator).
     * Never guesses on conflicting signals — returns SignalDirection.CONFLICT with a Bengali question.
     */
    fun parseSnapshot(
        snapshot: ScreenSnapshot,
        configuredPairs: List<String>,
        fallbackPair: String
    ): ParsedSignal {
        val redactedLines = snapshot.visibleTexts.map { SecretRedactor.redact(it).trim() }.filter { it.isNotBlank() }
        val joined = redactedLines.joinToString(" | ")

        // 1. Pair detection (explicit from screen vs fallback current pair)
        val matchedConfiguredPair = configuredPairs.firstOrNull { pair ->
            joined.contains(pair, ignoreCase = true) ||
                joined.contains(pair.replace(" (OTC)", ""), ignoreCase = true)
        }
        val regexPair = pairRegex.find(joined)?.groupValues?.getOrNull(1)
        val detectedPair = matchedConfiguredPair ?: regexPair ?: fallbackPair
        val isPairExplicit = matchedConfiguredPair != null || regexPair != null

        // 2. Price detection
        val matchedPrice = priceRegex.find(joined)?.groupValues?.getOrNull(1).orEmpty()

        // 3. Signal direction detection
        val hasUp = upRegex.containsMatchIn(joined)
        val hasDown = downRegex.containsMatchIn(joined)
        val hasNoSignal = noSignalRegex.containsMatchIn(joined)

        return when {
            hasUp && hasDown -> ParsedSignal(
                direction = SignalDirection.CONFLICT,
                pair = detectedPair,
                entryPrice = matchedPrice,
                certainty = CertaintyLevel.ASSUMPTION,
                reasonBn = "$detectedPair পেয়ারে একই স্ক্রিনে UP এবং DOWN দুইটিই দেখা গেছে — অনুমান না করে থামছি।",
                questionBn = "ApexPulse স্ক্রিনে UP ও DOWN দুটি শব্দই দেখা যাচ্ছে। আপনি এখন কোন সিগন্যালটি নিতে চান নাকি স্কিপ করবো?",
                isSimulated = snapshot.isSimulated
            )

            hasUp -> {
                val certainty = if (isPairExplicit && matchedPrice.isNotBlank()) {
                    CertaintyLevel.CERTAIN
                } else {
                    CertaintyLevel.ASSUMPTION
                }
                val reason = if (certainty == CertaintyLevel.CERTAIN) {
                    "$detectedPair পেয়ারে $matchedPrice প্রাইসে নিশ্চিত UP সিগন্যাল শনাক্ত হয়েছে।"
                } else {
                    "UP সিগন্যাল পাওয়া গেছে ($detectedPair)${if (matchedPrice.isBlank()) ", প্রাইস স্ক্রিনে অস্পষ্ট (অনুমান)" else ", পেয়ার অনুমানকৃত"}।"
                }
                ParsedSignal(
                    direction = SignalDirection.UP,
                    pair = detectedPair,
                    entryPrice = matchedPrice.ifBlank { "অস্পষ্ট" },
                    certainty = certainty,
                    reasonBn = reason,
                    isSimulated = snapshot.isSimulated
                )
            }

            hasDown -> {
                val certainty = if (isPairExplicit && matchedPrice.isNotBlank()) {
                    CertaintyLevel.CERTAIN
                } else {
                    CertaintyLevel.ASSUMPTION
                }
                val reason = if (certainty == CertaintyLevel.CERTAIN) {
                    "$detectedPair পেয়ারে $matchedPrice প্রাইসে নিশ্চিত DOWN সিগন্যাল শনাক্ত হয়েছে।"
                } else {
                    "DOWN সিগন্যাল পাওয়া গেছে ($detectedPair)${if (matchedPrice.isBlank()) ", প্রাইস স্ক্রিনে অস্পষ্ট (অনুমান)" else ", পেয়ার অনুমানকৃত"}।"
                }
                ParsedSignal(
                    direction = SignalDirection.DOWN,
                    pair = detectedPair,
                    entryPrice = matchedPrice.ifBlank { "অস্পষ্ট" },
                    certainty = certainty,
                    reasonBn = reason,
                    isSimulated = snapshot.isSimulated
                )
            }

            hasNoSignal -> ParsedSignal(
                direction = SignalDirection.NONE,
                pair = detectedPair,
                entryPrice = matchedPrice,
                certainty = CertaintyLevel.CERTAIN,
                reasonBn = "$detectedPair পেয়ারে কোনো সিগন্যাল নেই — অপেক্ষা না করে পরের পেয়ারে স্কিপ করা হবে।",
                isSimulated = snapshot.isSimulated
            )

            else -> ParsedSignal(
                direction = SignalDirection.NONE,
                pair = detectedPair,
                entryPrice = matchedPrice,
                certainty = CertaintyLevel.ASSUMPTION,
                reasonBn = "$detectedPair স্ক্রিনে স্পষ্ট UP/DOWN সিগন্যাল পাওয়া যায়নি (অনুমান: নো-সিগন্যাল হিসেবে স্কিপ)।",
                isSimulated = snapshot.isSimulated
            )
        }
    }
}
