package ai.trustshield.android.ui.theme

import ai.trustshield.android.ui.call.CallEvent
import ai.trustshield.android.ui.call.CallShieldReducer
import ai.trustshield.android.ui.call.CallStage
import ai.trustshield.android.ui.call.CallUiState
import ai.trustshield.android.ui.call.SessionPhase
import ai.trustshield.android.ui.call.SpeechChunk
import ai.trustshield.android.ui.call.StageSignal
import java.io.File
import java.lang.reflect.Modifier
import java.util.Locale
import ai.trustshield.android.data.preferences.UserPreferences
import ai.trustshield.android.ui.call.AlertSeverity
import ai.trustshield.android.ui.settings.hapticFor
import ai.trustshield.android.ui.settings.resolve
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * [SystemMotion] verification — the reduced-motion contract, proved on a plain JVM.
 *
 * No Robolectric, no instrumentation, no mocks: the policy is a function of `(Float?, Boolean)`, so
 * every row of the table in `SystemMotion`'s KDoc is asserted directly. [readAnimatorDurationScale]
 * is deliberately **not** exercised here — it needs a real `ContentResolver`, and the stub
 * `android.jar` used by JVM unit tests throws `RuntimeException("Stub!")` for `Settings.Global`
 * rather than returning a value, so a passing JVM test of the reader would prove nothing about a
 * device. It is verified by inspection only; see the lane report.
 *
 * One contract is asserted throughout, and it is written out exactly once, in [referenceCollapse]:
 *
 * > collapse == userPrefReducedMotion || (scale is a finite number <= 0f)
 *
 * `0.5f` and `2f` do **not** collapse, `null` does **not** collapse, and the user preference alone
 * is enough. Anything that disagrees with that expression is a bug in the policy.
 */
class SystemMotionTest {

    // ---------------------------------------------------------------- the contract, written once

    /** The documented contract, transcribed independently of the implementation under test. */
    private fun referenceCollapse(scale: Float?, pref: Boolean): Boolean =
        pref || (scale != null && scale.isFinite() && scale <= 0f)

    // ---------------------------------------------------------------- the individual rows

    @Test
    fun unreadableScaleDoesNotForceReducedMotion() {
        // A host that could not read Settings.Global must not silently switch motion off for
        // everyone; "unknown" is not "off".
        assertFalse(
            "null scale + pref off must keep motion",
            SystemMotion.mustCollapseTransitions(animatorDurationScale = null, userPrefReducedMotion = false)
        )
    }

    @Test
    fun unreadableScaleStillHonoursTheInAppSwitch() {
        // The app's own switch is a real user choice, so it survives an unreadable platform value.
        assertTrue(
            "null scale + pref on must still collapse",
            SystemMotion.mustCollapseTransitions(animatorDurationScale = null, userPrefReducedMotion = true)
        )
    }

    @Test
    fun zeroScaleIsTheSystemRemoveAnimationsSetting() {
        // Settings.Global.ANIMATOR_DURATION_SCALE == 0 is Android's "Remove animations".
        assertTrue(
            "scale 0 must collapse with the pref off (system floor)",
            SystemMotion.mustCollapseTransitions(animatorDurationScale = 0f, userPrefReducedMotion = false)
        )
        assertTrue(
            "scale 0 must collapse with the pref on",
            SystemMotion.mustCollapseTransitions(animatorDurationScale = 0f, userPrefReducedMotion = true)
        )
        assertEquals("the documented 'off' value is a pinned contract", 0f, SystemMotion.COLLAPSED_SCALE)
    }

    @Test
    fun nearZeroScaleIsNotZero() {
        // 0.1f is Android's slowest *non-zero* step: animations still run, so they are not removed.
        assertFalse(
            "scale 0.1 must not collapse",
            SystemMotion.mustCollapseTransitions(animatorDurationScale = 0.1f, userPrefReducedMotion = false)
        )
    }

    @Test
    fun halfScaleIsSlowMotionNotNoMotion() {
        // 0.5x is a request for slower transitions, not for none. Emulating the multiplier here
        // would double-apply it on top of the framework's own motion-duration scale.
        assertFalse(
            "scale 0.5 must not collapse",
            SystemMotion.mustCollapseTransitions(animatorDurationScale = 0.5f, userPrefReducedMotion = false)
        )
    }

    @Test
    fun defaultScaleKeepsMotion() {
        assertFalse(
            "scale 1 must not collapse",
            SystemMotion.mustCollapseTransitions(animatorDurationScale = 1f, userPrefReducedMotion = false)
        )
    }

    @Test
    fun fasterScaleKeepsMotion() {
        // 2x / 10x are faster, never "remove". A caller must not read "not 1f" as "reduced".
        assertFalse(
            "scale 2 must not collapse",
            SystemMotion.mustCollapseTransitions(animatorDurationScale = 2f, userPrefReducedMotion = false)
        )
        assertFalse(
            "scale 10 must not collapse",
            SystemMotion.mustCollapseTransitions(animatorDurationScale = 10f, userPrefReducedMotion = false)
        )
    }

    @Test
    fun appSwitchAloneCollapsesAtFullSystemSpeed() {
        // The in-app "Reduce animations" toggle works on a phone whose animator scale is 1.
        assertTrue(
            "pref on + scale 1 must collapse",
            SystemMotion.mustCollapseTransitions(animatorDurationScale = 1f, userPrefReducedMotion = true)
        )
    }

    @Test
    fun appSwitchOffCannotOverrideTheSystemFloor() {
        // The important direction: the two inputs OR, so turning the app switch off while Android
        // says "remove animations" must not bring the transitions back.
        assertTrue(
            "pref off + scale 0 must stay collapsed",
            SystemMotion.mustCollapseTransitions(animatorDurationScale = 0f, userPrefReducedMotion = false)
        )
    }

    @Test
    fun malformedNegativeAndNonFiniteScalesAreTreatedAsUnreadable() {
        // A negative duration cannot mean "animate", so it reads as off; NaN and the infinities are
        // not durations at all, so they read as unknown rather than as "off" or "on".
        assertTrue(
            "scale -1 must collapse",
            SystemMotion.mustCollapseTransitions(animatorDurationScale = -1f, userPrefReducedMotion = false)
        )
        assertFalse(
            "scale NaN must not collapse",
            SystemMotion.mustCollapseTransitions(animatorDurationScale = Float.NaN, userPrefReducedMotion = false)
        )
        assertFalse(
            "scale +Infinity must not collapse",
            SystemMotion.mustCollapseTransitions(
                animatorDurationScale = Float.POSITIVE_INFINITY,
                userPrefReducedMotion = false
            )
        )
        assertFalse(
            "scale -Infinity must not collapse",
            SystemMotion.mustCollapseTransitions(
                animatorDurationScale = Float.NEGATIVE_INFINITY,
                userPrefReducedMotion = false
            )
        )
    }

    @Test
    fun everyScaleAgreesWithTheDocumentedContract() {
        // Exhaustive sweep, including the values Android and OEMs actually write and the float
        // edges a corrupt setting could produce.
        val scales: List<Float?> = listOf(
            null,
            -100f,
            -1f,
            -0f,
            0f,
            Float.MIN_VALUE, // smallest positive float: a real, tiny animation duration
            0.01f,
            0.1f,
            0.25f,
            0.5f,
            0.75f,
            1f,
            1.5f,
            2f,
            3f,
            10f,
            Float.MAX_VALUE,
            Float.NaN,
            Float.POSITIVE_INFINITY,
            Float.NEGATIVE_INFINITY
        )
        for (scale in scales) {
            val systemAsks = referenceCollapse(scale, pref = false)
            for (pref in booleanArrayOf(false, true)) {
                val expected = referenceCollapse(scale, pref)
                val actual = SystemMotion.mustCollapseTransitions(
                    animatorDurationScale = scale,
                    userPrefReducedMotion = pref
                )
                assertEquals("scale=$scale pref=$pref must equal the documented contract", expected, actual)
            }
            // The narrow question must ignore the preference and answer only "does the OS ask for
            // it"; that is what lets a caller report "your phone asked for this" honestly.
            assertEquals(
                "systemRequestsReducedMotion($scale) must equal the contract's system half",
                systemAsks,
                SystemMotion.systemRequestsReducedMotion(scale)
            )
        }
        assertEquals("null is the only unreadable input tested", 1, scales.count { it == null })
    }

    @Test
    fun systemQuestionIsIndependentOfTheUserSwitch() {
        // The narrow helper must never consult the preference: it answers "does the OS ask for it".
        assertTrue(SystemMotion.systemRequestsReducedMotion(0f))
        assertTrue(SystemMotion.systemRequestsReducedMotion(-0.5f))
        assertFalse(SystemMotion.systemRequestsReducedMotion(null))
        assertFalse(SystemMotion.systemRequestsReducedMotion(0.5f))
        assertFalse(SystemMotion.systemRequestsReducedMotion(1f))
        assertFalse(SystemMotion.systemRequestsReducedMotion(Float.NaN))
    }

    @Test
    fun collapsedPolicyActuallyRemovesTheTransitionDuration() {
        // End-to-end of the contract that matters: the boolean feeds TsMotion.duration, and a
        // collapsed policy really yields a 0 ms token (so tween(...) is an instant jump, not a
        // shortened animation).
        for (scale in listOf<Float?>(0f, 1f, 0.5f, null)) {
            val collapse = SystemMotion.mustCollapseTransitions(scale, userPrefReducedMotion = false)
            val short = TsMotion.duration(TsTokens.MotionShortMs, collapse)
            val medium = TsMotion.duration(TsTokens.MotionMediumMs, collapse)
            if (collapse) {
                assertEquals("scale=$scale must yield 0 ms short", 0, short)
                assertEquals("scale=$scale must yield 0 ms medium", 0, medium)
            } else {
                assertEquals("scale=$scale must keep the short token", TsTokens.MotionShortMs, short)
                assertEquals("scale=$scale must keep the medium token", TsTokens.MotionMediumMs, medium)
                assertTrue("a kept token must stay inside the UI_SPEC band", short in TsTokens.MotionBandMs)
                assertTrue("a kept token must stay inside the UI_SPEC band", medium in TsTokens.MotionBandMs)
            }
        }
    }

    // ============================================================================================
    // 2. The transition kinds, enumerated from the production source
    //
    // Everything above proves the policy function. The sections below prove it is *applied*, and
    // they refuse to hard-code the list of transitions: the kinds are read out of
    // `app/src/main/java` at test time, so a newly added `animateXAsState` that forgets its
    // reduced-motion branch fails here instead of shipping. Nothing in this file may be satisfied by
    // restating a constant; every assertion exercises the production function that acts on it.
    // ============================================================================================

    /**
     * One non-essential transition production configures.
     *
     * [label] is the animation's own `label = "..."`, i.e. the name the production code gave the
     * kind, so a failure names the transition rather than a line number the reader has to look up.
     */
    private data class TransitionKind(
        val label: String,
        val tokenName: String,
        val tokenMs: Int,
        val where: String,
        val reducedMotionArgument: String
    ) {
        /** Names the kind, its token, the token's value and its source location in one string. */
        val describe: String
            get() = "$label (token $tokenName = $tokenMs ms) at $where, reduced-motion argument " +
                "`$reducedMotionArgument`"
    }

    /** `app/src/main/java/ai/trustshield/android`, found by walking up from the test working dir. */
    private val mainSourceRoot: File by lazy {
        val tails = listOf(
            "src/main/java/ai/trustshield/android",
            "app/src/main/java/ai/trustshield/android",
            "apps/android/app/src/main/java/ai/trustshield/android"
        )
        var dir: File? = File(System.getProperty("user.dir") ?: ".").absoluteFile
        repeat(8) {
            val current = dir
            if (current != null) {
                for (tail in tails) {
                    val candidate = File(current, tail)
                    if (candidate.isDirectory) return@lazy candidate
                }
                dir = current.parentFile
            }
        }
        throw AssertionError(
            "could not find ai/trustshield/android by walking up from " +
                "user.dir=${System.getProperty("user.dir")}; the transition-kind scan cannot run, " +
                "so this guard refuses to pass silently"
        )
    }

    private fun mainKotlinFiles(): List<File> {
        val files = mainSourceRoot.walkTopDown().filter { it.isFile && it.extension == "kt" }.toList()
        assertTrue(
            "the motion scan found only ${files.size} Kotlin files under ${mainSourceRoot.path}; a " +
                "scan this small would not prove anything",
            files.size >= 20
        )
        return files
    }

    private fun relativeName(file: File): String =
        file.absolutePath.removePrefix(mainSourceRoot.absolutePath + File.separator).replace('\\', '/')

    /**
     * The file's code lines, each with its real 1-based number.
     *
     * Comment and KDoc lines are dropped so that a doc example such as
     * ``tween(durationMillis = TsMotion.duration(...))`` in `SystemMotion`'s KDoc is never mistaken
     * for a call site.
     */
    private fun codeLines(file: File): List<Pair<Int, String>> =
        file.readText().lines()
            .mapIndexed { index, line -> (index + 1) to line }
            .filterNot { (_, line) ->
                val trimmed = line.trimStart()
                trimmed.startsWith("//") || trimmed.startsWith("*") || trimmed.startsWith("/*")
            }

    /** Index of the `)` that closes the `(` at [openParen], or -1 when it is not on this line. */
    private fun closeParenOf(line: String, openParen: Int): Int {
        var depth = 0
        for (index in openParen until line.length) {
            when (line[index]) {
                '(' -> depth++
                ')' -> {
                    depth--
                    if (depth == 0) return index
                }
            }
        }
        return -1
    }

    /** Splits a call's argument list on top-level commas only. */
    private fun splitArguments(arguments: String): List<String> {
        val parts = mutableListOf<String>()
        var depth = 0
        var start = 0
        for (index in arguments.indices) {
            when (arguments[index]) {
                '(', '[', '{' -> depth++
                ')', ']', '}' -> depth--
                ',' -> if (depth == 0) {
                    parts.add(arguments.substring(start, index))
                    start = index + 1
                }
            }
        }
        parts.add(arguments.substring(start))
        return parts.map { it.trim() }
    }

    /**
     * Every motion token the design system exposes, discovered by reflecting over the two objects
     * that declare them, so a newly added `Motion*Ms` is checked instead of ignored.
     *
     * `TsTokens` and `TsMotion.Token` are plain Kotlin objects whose motion tokens are `const val
     * Int`, which on the JVM are static int fields: readable here without a device, and readable
     * *generically*, which is what makes "new kind, no coverage" impossible.
     */
    private fun motionTokens(): Map<String, Int> {
        val owners = listOf(
            "TsTokens" to TsTokens::class.java,
            "TsMotion.Token" to TsMotion.Token::class.java
        )
        val values = linkedMapOf<String, Int>()
        val declaredAs = linkedMapOf<String, String>()
        val problems = mutableListOf<String>()
        for ((owner, type) in owners) {
            val fields = try {
                type.declaredFields
            } catch (t: Throwable) {
                throw AssertionError(
                    "could not reflect over $owner ($t): the motion-token scan cannot run, so this " +
                        "guard refuses to pass silently"
                )
            }
            for (field in fields) {
                if (!MOTION_TOKEN_NAME.matches(field.name)) continue
                if (field.type.name != "int") continue
                if (!Modifier.isStatic(field.modifiers)) {
                    problems.add(
                        "$owner.${field.name} looks like a motion token but is not a `const val`, so " +
                            "it cannot be read on the JVM; declare it `const val ${field.name}: Int`"
                    )
                    continue
                }
                field.isAccessible = true
                val value = field.getInt(null)
                val previous = values[field.name]
                if (previous != null && previous != value) {
                    problems.add(
                        "$owner.${field.name} = $value ms but ${declaredAs[field.name]} = " +
                            "$previous ms: one token with two values, so a screen's duration depends " +
                            "on which alias it imported"
                    )
                } else {
                    values[field.name] = value
                    declaredAs[field.name] = "$owner.${field.name}"
                }
            }
        }
        assertTrue(
            "the motion-token reflection found problems:\n  " + problems.joinToString("\n  "),
            problems.isEmpty()
        )
        assertTrue(
            "no motion token (`const val Motion*Ms: Int`) was found on TsTokens or TsMotion.Token; " +
                "either the token API was renamed or this scan is broken",
            values.isNotEmpty()
        )
        return values
    }

    /**
     * Every call site of [TS_MOTION_DURATION] in production source, as a [TransitionKind].
     *
     * A call site is only accepted when it (1) passes exactly two arguments, (2) names a motion
     * token this test can resolve, and (3) sits in an animation that declares a `label = "..."`.
     * Anything else is reported as a problem rather than skipped: a transition this scan cannot read
     * is a transition nobody can prove is reduced-motion aware.
     */
    private fun transitionKinds(): List<TransitionKind> {
        val tokens = motionTokens()
        val kinds = mutableListOf<TransitionKind>()
        val problems = mutableListOf<String>()
        for (file in mainKotlinFiles()) {
            val relative = relativeName(file)
            for ((lineNumber, line) in codeLines(file)) {
                var cursor = line.indexOf(TS_MOTION_DURATION)
                while (cursor >= 0) {
                    val openParen = cursor + TS_MOTION_DURATION.length
                    val closeParen = closeParenOf(line, openParen)
                    if (closeParen < 0) {
                        problems.add(
                            "$relative:$lineNumber: $TS_MOTION_DURATION(...) arguments span lines; " +
                                "keep the call on one line so its reduced-motion argument can be read"
                        )
                        break
                    }
                    val arguments = splitArguments(line.substring(openParen + 1, closeParen))
                    val tokenName = arguments.firstOrNull()?.substringAfterLast('.') ?: ""
                    val tokenMs = tokens[tokenName]
                    val searchFrom = minOf(file.readText().length, offsetOf(file, lineNumber) + closeParen)
                    val label = LABEL.find(line)?.groupValues?.get(1)
                        ?: LABEL.find(file.readText().substring(searchFrom).take(MAX_LABEL_LOOKAHEAD))
                            ?.groupValues?.get(1)
                    if (arguments.size != 2) {
                        problems.add(
                            "$relative:$lineNumber: $TS_MOTION_DURATION(${arguments.joinToString(", ")}) " +
                                "took ${arguments.size} argument(s); the contract is " +
                                "(tokenMs, reducedMotion)"
                        )
                    } else if (tokenMs == null) {
                        problems.add(
                            "$relative:$lineNumber: `${arguments.firstOrNull()}` is not a motion token " +
                                "this test can resolve (known: ${tokens.keys.joinToString(", ")}); add " +
                                "the token to TsTokens/TsMotion.Token as a `const val Motion*Ms: Int`"
                        )
                    } else if (label == null) {
                        problems.add(
                            "$relative:$lineNumber: the animation around $TS_MOTION_DURATION(...) has no " +
                                "label = \"...\", so this transition kind cannot be named in a failure"
                        )
                    } else {
                        kinds.add(
                            TransitionKind(
                                label = label,
                                tokenName = tokenName,
                                tokenMs = tokenMs,
                                where = "$relative:$lineNumber",
                                reducedMotionArgument = arguments[1]
                            )
                        )
                    }
                    cursor = line.indexOf(TS_MOTION_DURATION, closeParen)
                }
            }
        }
        assertTrue(
            "the transition-kind scan found problems:\n  " + problems.joinToString("\n  "),
            problems.isEmpty()
        )
        return kinds
    }

    /** Absolute character offset of the first character of [lineNumber] in [file]. */
    private fun offsetOf(file: File, lineNumber: Int): Int {
        val lines = file.readText().lines()
        var offset = 0
        for (index in 0 until minOf(lineNumber - 1, lines.size)) offset += lines[index].length + 1
        return offset
    }

    private fun collapsedFor(kind: TransitionKind, scale: Float?, pref: Boolean): Int =
        TsMotion.duration(kind.tokenMs, SystemMotion.mustCollapseTransitions(scale, pref))

    // ============================================================================================
    // 3. (a) Scale zero removes the transition in every kind, and a near-zero scale leaves nothing
    //        perceivable either
    // ============================================================================================

    @Test
    fun animatorScaleZeroRemovesTheTransitionInEveryKind() {
        val kinds = transitionKinds()
        assertTrue(
            "no $TS_MOTION_DURATION call site was found in production source, so there is nothing to " +
                "check; the scan is broken or every transition was removed",
            kinds.isNotEmpty()
        )

        for (kind in kinds) {
            for (scale in HARD_OFF_SCALES) {
                assertTrue(
                    "${kind.describe}: animator scale $scale is Android's remove-animations, so the " +
                        "policy must collapse this transition, and it did not",
                    SystemMotion.mustCollapseTransitions(scale, userPrefReducedMotion = false)
                )
                assertEquals(
                    "${kind.describe}: animator scale $scale must remove this transition, not shorten it",
                    0,
                    collapsedFor(kind, scale, pref = false)
                )
                assertEquals(
                    "${kind.describe}: animator scale $scale with the in-app switch also on must stay 0 ms",
                    0,
                    collapsedFor(kind, scale, pref = true)
                )
            }

            // The in-app switch alone removes it too, on a phone whose scale is 1 or 2.
            for (scale in listOf<Float?>(null, 1f, 2f)) {
                assertEquals(
                    "${kind.describe}: the in-app reduce-motion switch must remove this transition at " +
                        "animator scale $scale",
                    0,
                    collapsedFor(kind, scale, pref = true)
                )
            }
        }
    }

    @Test
    fun animatorScaleUpToFiveHundredthsLeavesNoPerceivableTransitionInAnyKind() {
        for (kind in transitionKinds()) {
            for (scale in NEAR_ZERO_SCALES) {
                val decidedMs = collapsedFor(kind, scale, pref = false)
                val onScreenMs = decidedMs.toDouble() * scale.toDouble()
                assertTrue(
                    "${kind.describe}: at animator scale $scale the transition is configured for " +
                        "$decidedMs ms, which runs " + format1(onScreenMs) + " ms on screen; that is " +
                        "not below one 60 Hz frame (${format1(ONE_FRAME_MS)} ms), so a user who asked " +
                        "for no motion would still see it",
                    onScreenMs < ONE_FRAME_MS
                )
                assertTrue(
                    "${kind.describe}: at animator scale $scale the transition got longer " +
                        "(${format1(onScreenMs)} ms on screen vs ${kind.tokenMs} ms full), which a " +
                        "motion scale may never do",
                    onScreenMs <= kind.tokenMs
                )
            }
        }
    }

    // ============================================================================================
    // 4. (b) Every essential duration is inside 180..240 ms, and reduced motion never removes the
    //        state change itself
    // ============================================================================================

    @Test
    fun everyEssentialDurationSitsInTheBandAndStaysBounded() {
        val band = TsTokens.MotionBandMs
        assertEquals("the documented motion band must start at 180 ms", 180, band.first)
        assertEquals("the documented motion band must end at 240 ms", 240, band.last)
        assertFalse("179 ms must be outside the documented band", 179 in band)
        assertFalse("241 ms must be outside the documented band", 241 in band)

        val kinds = transitionKinds()
        assertTrue("no transition kind was found to measure", kinds.isNotEmpty())
        for (kind in kinds) {
            assertTrue(
                "${kind.describe}: the essential duration must sit inside ${band.first}..${band.last} ms " +
                    "inclusive (UI_SPEC \"Tokens and motion\")",
                kind.tokenMs in band
            )
            val full = TsMotion.duration(kind.tokenMs, reducedMotion = false)
            assertEquals(
                "${kind.describe}: full motion must keep the essential duration, not scale it",
                kind.tokenMs,
                full
            )
            assertTrue(
                "${kind.describe}: a full-motion duration of $full ms is not a bounded positive " +
                    "duration; a sentinel here means an animation that never completes",
                full in 1 until MAX_BOUNDED_MS
            )
            val reduced = TsMotion.duration(kind.tokenMs, reducedMotion = true)
            assertEquals("${kind.describe}: reduced motion must remove the transition", 0, reduced)
            assertTrue(
                "${kind.describe}: reduced motion gave $reduced ms where full motion gives $full ms; " +
                    "reduced motion may only shorten, never lengthen",
                reduced <= full
            )
        }

        // TsMotion.Token is an alias of TsTokens; two sources of truth would let one screen keep
        // animating after the other collapsed.
        assertEquals(
            "TsMotion.Token.MotionShortMs must alias TsTokens.MotionShortMs",
            TsTokens.MotionShortMs,
            TsMotion.Token.MotionShortMs
        )
        assertEquals(
            "TsMotion.Token.MotionMediumMs must alias TsTokens.MotionMediumMs",
            TsTokens.MotionMediumMs,
            TsMotion.Token.MotionMediumMs
        )
    }

    @Test
    fun everyKindHasAReducedMotionBranchAndNoKindIsUnused() {
        val kinds = transitionKinds()
        assertTrue("no transition kind was found", kinds.isNotEmpty())

        val withoutBranch = kinds.filterNot { it.reducedMotionArgument.lowercase().contains("reduced") }
            .map { "${it.describe}: its duration ignores the reduced-motion decision, so a " +
                "reduced-motion user still gets this animation" }
        assertTrue(
            "these transitions are configured without a reduced-motion branch:\n  " +
                withoutBranch.joinToString("\n  "),
            withoutBranch.isEmpty()
        )

        val duplicateLabels = kinds.groupBy { it.label }.filterValues { it.size > 1 }.keys
        assertTrue(
            "these transition kinds share a label, so a failure could not name the right one: " +
                duplicateLabels.joinToString(", "),
            duplicateLabels.isEmpty()
        )

        val used = kinds.map { it.tokenName }.toSet()
        val unused = motionTokens().keys.filterNot { it in used }
        assertTrue(
            "these motion tokens are declared but applied to no transition; either wire them " +
                "through $TS_MOTION_DURATION(...) or delete them: " + unused.joinToString(", "),
            unused.isEmpty()
        )
    }

    @Test
    fun reducedMotionRemovesTheTransitionButStillDeliversTheStateChange() {
        val withMotion = driveToCritical(reducedMotion = false)
        val withoutMotion = driveToCritical(reducedMotion = true)

        assertTrue("the control run must not be in reduced-motion mode", !withMotion.reducedMotion)
        assertTrue("the reduced run must be in reduced-motion mode", withoutMotion.reducedMotion)

        // A reduced-motion user must still be told what changed, statically: same tone, same
        // released warning, same lit stages, same confidence. Only the transition time differs.
        assertEquals(
            "reduced motion must not change the risk tone the user is shown",
            withMotion.tone,
            withoutMotion.tone
        )
        assertEquals(
            "reduced motion must not drop the released warning",
            withMotion.alert,
            withoutMotion.alert
        )
        assertEquals(
            "reduced motion must not un-light a stage chip",
            withMotion.litStages,
            withoutMotion.litStages
        )
        assertEquals(
            "reduced motion must not change the confidence reading",
            withMotion.confidence,
            withoutMotion.confidence
        )
        assertEquals(
            "reduced motion must not change the haptic decision",
            withMotion.hapticPulses,
            withoutMotion.hapticPulses
        )
        assertEquals("the fixture must reach the high-risk tone", RiskTone.RED, withoutMotion.tone)
        assertEquals(
            "the fixture must release a critical alert",
            AlertSeverity.CRITICAL,
            withoutMotion.alert?.severity
        )

        for (kind in transitionKinds()) {
            assertEquals(
                "${kind.describe}: for a reduced-motion user the transition must be 0 ms while the " +
                    "end state above still paints",
                0,
                TsMotion.duration(kind.tokenMs, withoutMotion.reducedMotion)
            )
            assertEquals(
                "${kind.describe}: a full-motion user must keep the essential duration",
                kind.tokenMs,
                TsMotion.duration(kind.tokenMs, withMotion.reducedMotion)
            )
        }
    }

    // ============================================================================================
    // 5. (c) Nothing is infinite, repeating or pulsing
    // ============================================================================================

    @Test
    fun nothingReachableFromTheMotionApiCanRepeatLoopOrPulse() {
        val owners = listOf("TsMotion" to TsMotion::class.java, "TsMotion.Token" to TsMotion.Token::class.java)
        val flags = mutableListOf<Pair<String, Boolean>>()
        val counts = mutableListOf<Pair<String, Int>>()
        for ((owner, type) in owners) {
            for (field in type.declaredFields) {
                if (!Modifier.isStatic(field.modifiers)) continue
                if (!REPEATISH.containsMatchIn(field.name)) continue
                field.isAccessible = true
                when (field.type.name) {
                    "boolean" -> flags.add("$owner.${field.name}" to field.getBoolean(null))
                    "int" -> counts.add("$owner.${field.name}" to field.getInt(null))
                    else -> Unit
                }
            }
        }

        assertTrue(
            "the motion API no longer declares any repeat/loop/infinite/pulse constant, so this " +
                "guard has nothing to hold: the no-pulsing rule must stay expressed in code " +
                "(TsMotion.CRITICAL_ALERT_REPEATS)",
            flags.isNotEmpty()
        )
        val pulsing = flags.filter { it.second }.map { it.first }
        assertTrue(
            "these motion constants allow repetition, so an alert built from them would pulse " +
                "(UI_SPEC: no pulsing critical alert): " + pulsing.joinToString(", "),
            pulsing.isEmpty()
        )
        val repeating = counts.filter { it.second > 1 }.map { "${it.first} = ${it.second}" }
        assertTrue(
            "these motion constants are repeat counts above 1, so an animation built from them " +
                "would loop: " + repeating.joinToString(", "),
            repeating.isEmpty()
        )

        for (kind in transitionKinds()) {
            val full = TsMotion.duration(kind.tokenMs, reducedMotion = false)
            assertTrue(
                "${kind.describe}: a duration of $full ms is not a bounded transition; a sentinel " +
                    "such as Int.MAX_VALUE means 'forever'",
                full in 1 until MAX_BOUNDED_MS
            )
        }

        val motionFiles = mainKotlinFiles().filter { relativeName(it).contains("/ui/theme/") }
        assertTrue(
            "the theme package was not found, so the infinite-animation scan cannot run",
            motionFiles.isNotEmpty()
        )
        val offences = motionFiles.flatMap { file ->
            val text = file.readText()
            FORBIDDEN_ANIMATION.filter { text.contains(it) }
                .map { "${relativeName(file)}: $it" }
        }
        assertTrue(
            "the motion API configures an infinite or repeating animation; UI_SPEC forbids a " +
                "pulsing critical alert:\n  " + offences.joinToString("\n  "),
            offences.isEmpty()
        )
    }

    // ============================================================================================
    // 6. (d) One haptic per changed high-risk state, never per ASR chunk
    // ============================================================================================

    @Test
    fun theHapticFiresOnceForAChangedHighRiskStateAndNeverPerChunk() {
        var state = ready()
        val toneSeries = mutableListOf<RiskTone>()

        fun advance(event: CallEvent) {
            state = CallShieldReducer.reduce(state, event)
            toneSeries.add(state.tone)
        }

        advance(CallEvent.Chunk(clearChunk("Main CBI se Inspector Rathore bol raha hoon", authorityClaim)))
        advance(CallEvent.Chunk(clearChunk("Yeh confidential case hai, kisi ko mat batana", secrecyPush)))
        assertEquals("two stages without an ask are watch level, not high risk", RiskTone.GREEN, state.tone)
        assertEquals("watch level must not pulse", 0, state.hapticPulses)

        advance(CallEvent.Chunk(clearChunk("Case clear karne ke liye 50,000 bhejo", moneyAsk)))
        assertEquals("ask plus two stages must release the high-risk tone", RiskTone.RED, state.tone)
        assertEquals("entering high risk must pulse exactly once", 1, state.hapticPulses)
        assertEquals("the latch must record the tone that pulsed", RiskTone.RED, state.lastHapticTone)

        // A burst of chunks at the same tone: one haptic, no matter how many chunks arrive.
        repeat(8) { index ->
            advance(CallEvent.Chunk(clearChunk("aur baat $index", StageSignal(CallStage.URGENCY, "abhi turant $index"))))
        }
        assertEquals("eight further chunks at the same tone must not pulse again", 1, state.hapticPulses)

        val redChunks = toneSeries.count { it == RiskTone.RED }
        assertEquals("the burst must actually have been at the high-risk tone, not below it", 9, redChunks)
        val entries = toneSeries.indices.count { index ->
            toneSeries[index] == RiskTone.RED && (index == 0 || toneSeries[index - 1] != RiskTone.RED)
        }
        assertEquals(
            "the tone changed into high risk exactly once, so exactly one pulse is allowed",
            1,
            entries
        )
        assertEquals("one pulse per changed high-risk state, not per chunk", entries, state.hapticPulses)
    }

    @Test
    fun stopProcessDeathAndScreenExitAllResetTheOncePerStateLatch() {
        // --- Stop, then Start: the same session ends and a new one begins.
        var state = reachCritical(ready())
        assertEquals("entering high risk must pulse once", 1, state.hapticPulses)
        state = CallShieldReducer.reduce(state, CallEvent.Stop)
        assertEquals("Stop is not a haptic event", 1, state.hapticPulses)
        assertEquals("Stop must end the session", SessionPhase.STOPPED, state.phase)

        state = CallShieldReducer.reduce(state, CallEvent.Start)
        assertEquals("Start after Stop must begin a new listening session", SessionPhase.LISTENING, state.phase)
        assertEquals("a new session starts with no released warning", RiskTone.NEUTRAL, state.tone)
        assertNull("a new session must start unlatched, or it could never warn", state.lastHapticTone)
        assertEquals("a new session must not invent a pulse", 1, state.hapticPulses)

        state = reachCritical(state)
        assertEquals("a session resumed after Stop must be able to warn again", 2, state.hapticPulses)

        // --- Process death and screen exit. `CallUiState` has no saved-state codec and the call
        // route holds it in `remember` (AppScreens.kt), so both a killed process and a screen exit
        // rebuild the reducer from its defaults. That cold state must be unlatched.
        val afterProcessDeath = CallUiState()
        assertEquals("a cold start must begin with no pulses", 0, afterProcessDeath.hapticPulses)
        assertNull("a cold start must begin unlatched", afterProcessDeath.lastHapticTone)
        assertEquals("a cold start must not carry a tone", RiskTone.NEUTRAL, afterProcessDeath.tone)

        val warnedAfterProcessDeath = reachCritical(ready(afterProcessDeath))
        assertEquals(
            "a session started after process death must warn again (fresh latch)",
            1,
            warnedAfterProcessDeath.hapticPulses
        )
        assertEquals(RiskTone.RED, warnedAfterProcessDeath.tone)

        val warnedAfterScreenExit = reachCritical(ready(CallUiState()))
        assertEquals(
            "a session started after a screen exit must warn again (fresh latch)",
            1,
            warnedAfterScreenExit.hapticPulses
        )
    }

    @Test
    fun theReducersHapticGateAndTheSharedHapticRuleCannotDiverge() {
        val runs = mutableListOf<HapticRun>()
        for (enabled in booleanArrayOf(true, false)) {
            for (motionReduced in booleanArrayOf(false, true)) {
                val suffix = " (haptics=$enabled, reducedMotion=$motionReduced)"

                // (1) watch level into high risk: a CHANGED high-risk state.
                var changed = settings(ready(), enabled, motionReduced)
                val beforeChanged = changed.hapticPulses
                changed = reachCritical(changed)
                runs.add(
                    HapticRun(
                        "entered high risk$suffix",
                        enabled,
                        motionReduced,
                        changed.hapticPulses - beforeChanged,
                        transitionedToHighRisk = true
                    )
                )

                // (2) another chunk while already high risk: the state is unchanged.
                val beforeSame = changed.hapticPulses
                changed = CallShieldReducer.reduce(
                    changed,
                    CallEvent.Chunk(clearChunk("aur baat", StageSignal(CallStage.URGENCY, "abhi turant")))
                )
                runs.add(
                    HapticRun(
                        "stayed at the same high-risk tone$suffix",
                        enabled,
                        motionReduced,
                        changed.hapticPulses - beforeSame,
                        transitionedToHighRisk = false
                    )
                )

                // (3) caution only: never high risk.
                var partial = settings(ready(), enabled, motionReduced)
                val beforePartial = partial.hapticPulses
                partial = CallShieldReducer.reduce(
                    partial,
                    CallEvent.Chunk(clearChunk("jo OTP aaya hai batao", otpAsk))
                )
                runs.add(
                    HapticRun(
                        "caution only, never high risk$suffix",
                        enabled,
                        motionReduced,
                        partial.hapticPulses - beforePartial,
                        transitionedToHighRisk = false
                    )
                )
            }
        }

        for (run in runs) {
            val effects = resolve(
                UserPreferences(haptics = run.hapticsEnabled, reducedMotion = run.reducedMotion),
                systemInDarkTheme = false
            )
            val sharedRuleSaysPulse = hapticFor(effects, run.transitionedToHighRisk)
            assertEquals(
                "${run.name}: the reducer pulsed ${run.added} time(s) but the shared rule " +
                    "(PreferenceEffects.hapticFor) says ${if (sharedRuleSaysPulse) 1 else 0}; two " +
                    "implementations of one rule must not disagree",
                if (sharedRuleSaysPulse) 1 else 0,
                run.added
            )
        }

        assertTrue("the matrix must contain a pulsing case", runs.any { it.added == 1 })
        assertTrue("the matrix must contain a silent case", runs.any { it.added == 0 })
        assertEquals("every run was recorded", 12, runs.size)
    }

    // ============================================================================================
    // Fixtures and helpers for sections 3-6
    // ============================================================================================

    private data class HapticRun(
        val name: String,
        val hapticsEnabled: Boolean,
        val reducedMotion: Boolean,
        val added: Int,
        val transitionedToHighRisk: Boolean
    )

    private val authorityClaim = StageSignal(
        stage = CallStage.AUTHORITY,
        quote = "Main Mumbai Cyber Crime se Inspector Rathore bol raha hoon"
    )
    private val secrecyPush = StageSignal(
        stage = CallStage.SECRECY_ISOLATION,
        quote = "Yeh confidential case hai, kisi ko mat batana"
    )
    private val moneyAsk = StageSignal(
        stage = CallStage.ASK,
        quote = "Case clear karne ke liye 50,000 RBI verification account mein bhejo",
        moneyOrCredentialAsk = true
    )
    private val otpAsk = StageSignal(
        stage = CallStage.ASK,
        quote = "Jo OTP aaya hai woh batao",
        moneyOrCredentialAsk = true
    )

    /** Consent given, mic granted, recogniser available, session listening. */
    private fun ready(base: CallUiState = CallUiState()): CallUiState {
        var state = CallShieldReducer.reduce(base, CallEvent.GiveConsent)
        state = CallShieldReducer.reduce(state, CallEvent.MicPermissionGranted)
        state = CallShieldReducer.reduce(state, CallEvent.RecognizerAvailable)
        return CallShieldReducer.reduce(state, CallEvent.Start)
    }

    private fun settings(state: CallUiState, hapticsEnabled: Boolean, reducedMotion: Boolean): CallUiState {
        var next = CallShieldReducer.reduce(state, CallEvent.SetHaptics(hapticsEnabled))
        next = CallShieldReducer.reduce(next, CallEvent.SetReducedMotion(reducedMotion))
        return next
    }

    /** Authority + secrecy + a money ask: the documented critical pattern. */
    private fun reachCritical(state: CallUiState): CallUiState {
        var next = CallShieldReducer.reduce(
            state,
            CallEvent.Chunk(clearChunk("Main CBI se Inspector Rathore bol raha hoon", authorityClaim))
        )
        next = CallShieldReducer.reduce(
            next,
            CallEvent.Chunk(clearChunk("Yeh confidential case hai, kisi ko mat batana", secrecyPush))
        )
        return CallShieldReducer.reduce(
            next,
            CallEvent.Chunk(clearChunk("Case clear karne ke liye 50,000 bhejo", moneyAsk))
        )
    }

    private fun driveToCritical(reducedMotion: Boolean): CallUiState =
        reachCritical(settings(ready(), hapticsEnabled = true, reducedMotion = reducedMotion))

    private fun clearChunk(text: String, vararg signals: StageSignal): SpeechChunk =
        SpeechChunk(asrConfidence = 0.92f, signals = signals.toList(), text = text)

    private fun format1(value: Double): String = String.format(Locale.ROOT, "%.1f", value)

    private companion object {
        /** The one production entry point every non-essential transition must go through. */
        const val TS_MOTION_DURATION = "TsMotion.duration"

        /** Matches a motion token's name, e.g. `MotionShortMs`. */
        val MOTION_TOKEN_NAME = Regex("Motion[A-Za-z0-9]*Ms")

        /** The animation's own name for the kind, e.g. `label = "riskContainer"`. */
        val LABEL = Regex("label\\s*=\\s*\"([^\"]+)\"")

        /** Names that would let an animation repeat, loop, pulse or cycle forever. */
        val REPEATISH = Regex("(?i).*(REPEAT|LOOP|INFINITE|PULSE|CYCLE).*")

        val FORBIDDEN_ANIMATION = listOf(
            "rememberInfiniteTransition",
            "infiniteRepeatable",
            "InfiniteTransition",
            "RepeatMode."
        )

        /** Scales that mean "animations are off" on Android or are malformed into meaning it. */
        val HARD_OFF_SCALES: List<Float> = listOf(0f, -0f, -0.5f, -1f, -100f)

        /** Scales that are not exactly off but are far too small to perceive a 240 ms transition. */
        val NEAR_ZERO_SCALES: List<Float> = listOf(0.05f, 0.049f, 0.01f, 0.001f, Float.MIN_VALUE)

        /**
         * One 60 Hz frame. A transition shorter than this cannot be seen as motion at all, which is
         * what "no non-essential transition" has to mean for a scale that is not exactly zero.
         */
        const val ONE_FRAME_MS = 16.7

        /** Anything longer than this is not a transition; it can only be a "never ends" sentinel. */
        const val MAX_BOUNDED_MS = 1000

        /** How far after the call site an animation's `label = "..."` may sit. */
        const val MAX_LABEL_LOOKAHEAD = 300
    }
}
