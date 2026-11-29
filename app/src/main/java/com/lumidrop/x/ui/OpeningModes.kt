package com.lumidrop.x.ui

/**
 * ══ PASS 31 — the sheets' OPENING-MODE model, as pure decisions ══
 *
 * The Files and Music sheets each resolve WHERE to open through one shared,
 * side-effect-free decision object. Every input is an explicit parameter —
 * no SharedPreferences, no Context, no I/O — so the entire decision table
 * (the fresh-install defaults, the legacy-compat behavior, the specific
 * mode's priority, the mutual exclusivity of the two modes, and the
 * per-sheet independence) is pinnable on the JVM (see
 * Pass31OpeningModesTest). The sheets stay thin: they read their OWN keys,
 * hand the values here, and only then walk/validate the chosen directory
 * against the live filesystem.
 *
 * The two modes are MUTUALLY EXCLUSIVE BY CONSTRUCTION — one stored string
 * per sheet, never two independent toggles; "last" is the fresh-install
 * default for both sheets.
 */
object OpeningModes {
    const val LAST = "last"
    const val SPECIFIC = "specific"

    /** The Files sheet's opening decision. */
    sealed class FilesTarget {
        /** Open on the storage root (nothing remembered, remembering off, or
         *  a specific mode with no stored pick — a defensive shape the UI
         *  never writes). */
        object Root : FilesTarget()

        /** Open on the user-configured directory (validated by the sheet
         *  against the live filesystem — never trusted). */
        data class Specific(val path: String) : FilesTarget()

        /** Open on the last genuinely browsed directory (the legacy
         *  Remember-last-opened behavior, byte-for-byte). */
        data class Remembered(val path: String) : FilesTarget()
    }

    /**
     * The Files sheet's opening-directory decision.
     *
     *  * `mode == "specific"` with a stored pick wins — browsing around can
     *    never silently replace it (Scenario C), and it persists across
     *    restarts (Scenario F).
     *  * A NULL mode — a user who never touched the Pass-31 picker, i.e.
     *    every EXISTING installation at upgrade time — resolves through the
     *    legacy keys exactly as the sheet always did: remember-on → the
     *    remembered directory (Scenario A), remember-off → the root. No
     *    stored behavior is reset by the update (§7).
     *  * Remembering never consults the specific pick and vice versa: the
     *    two modes share no state path.
     */
    fun filesOpeningTarget(mode: String?, specificDir: String?, rememberedDir: String?, rememberEnabled: Boolean): FilesTarget {
        if (mode == SPECIFIC) {
            return if (specificDir != null) FilesTarget.Specific(specificDir) else FilesTarget.Root
        }
        if (rememberEnabled) {
            return if (rememberedDir != null) FilesTarget.Remembered(rememberedDir) else FilesTarget.Root
        }
        return FilesTarget.Root
    }

    /**
     * The Music sheet's opening-scope decision: the browsing scope to open
     * on, or null for the folder list (the sheet's default scope).
     *
     *  * `mode == "specific"` with a stored pick wins; the pick is resolved
     *    against the LIVE library by the sheet (a folder with no music
     *    falls back honestly — the configuration is never silently
     *    replaced).
     *  * "last" (the fresh-install default) → the remembered scope, null
     *    when nothing was ever remembered (identical to the sheet's
     *    pre-Pass-31 opening, so adding the feature changes no first-run
     *    experience).
     *  * Unknown mode values degrade to "last", never to a crash.
     */
    fun musicOpeningScope(mode: String, specificDir: String?, rememberedScope: String?): String? =
        if (mode == SPECIFIC && specificDir != null) specificDir else rememberedScope

    /**
     * ══ PASS 33 — the visit-time announcement for the Files sheet's ──
     * specific mode, as a pure decision (pinnable on the JVM, exactly like
     * the rest of this object).
     *
     * Pass 31 announced EVERY open in specific mode ("Opening your
     * configured folder") — a mode the user deliberately configured, so
     * the toast fired on EVERY visit to the sheet and read as noise. The
     * happy path is now SILENT: the sheet visibly opening in the
     * configured folder is its own feedback, and the sheet header carries
     * the folder's name. An announcement is reserved for the honest
     * FALLBACKS — the configured folder was unreachable and the sheet
     * opened somewhere else, which the user must know because their
     * configuration wasn't honored:
     *  * resolved+fellBack → the nearest reachable ancestor was opened
     *    (byte-for-byte the Pass-31 fallback text);
     *  * unresolved → the entire volume was unreachable, the internal
     *    root opened (likewise).
     */
    fun filesVisitAnnouncement(resolved: Boolean, fellBack: Boolean): String? = when {
        !resolved -> "The configured folder isn't available — opened internal storage (change it from the ⋮ menu)"
        fellBack -> "The configured folder isn't available — opened the nearest reachable location (change it from the ⋮ menu)"
        else -> null
    }
}
