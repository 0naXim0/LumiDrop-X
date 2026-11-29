# LumiDrop X — Release Notes — v1.0.8 (versionCode 98)

## What changed in 1.0.8

> **This is the Pass 33 build of 1.0.8** (the version is deliberately
> unchanged; the artifact below replaces the Pass 32 build — same signing
> identity, same version, an in-place update). Pass 33 addition:
> - **Fixed: the "Opening your configured folder" popup no longer shows
>   on every visit.** When Files is set to "Open in specific folder", the
>   sheet now opens silently in that folder (the folder's name is right
>   there in the header) — the popup appeared on every single visit and
>   was pure noise. It still appears ONLY when something is actually
>   wrong: if the configured folder is unreachable (unmounted or
>   permission-revoked), the honest message about where you landed
>   instead stays exactly as before. Music was already silent on the
>   normal open and is unchanged.

> **The Pass 32 build of 1.0.8** (the earlier artifact of this same
> version — the pass that rebuilt the universal clipboard-copy core so
> Copy works on iPad 4 / iOS 10-class browsers, with a last-resort
> pre-selected manual-copy surface for locked-down browsers) is
> documented below; everything it shipped is included here.

> **The Pass 31 build of 1.0.8** (the earlier artifact of this same version —
> the pass that made the Files sheet open instantly and added per-sheet
> starting-folder modes to Files and Music) is documented below; everything
> it shipped is included here. Pass 31 additions:
> - **The Files sheet opens faster**, especially the first open after
>   launch: the start-up prewarm now warms the directory the sheet will
>   actually open on (the remembered or configured one, not just the
>   storage root), the heaviest start-up scan no longer runs ahead of the
>   quick steps a first open needs, and each open performs one storage
>   probe instead of two.
> - **New: choose a starting folder for Files and Music.** Each sheet's
>   ⋮ menu now offers two mutually exclusive opening modes — "Remember
>   last opened folder" (the previous behavior, still the default) and
>   "Open in specific folder…" (pick any folder on internal or removable
>   storage; it persists across restarts and is revalidated on every open,
>   with a safe fallback if it becomes unavailable). Files and Music keep
>   completely independent settings. No new permissions.
> - Note for long-time Files users: the old "tap Remember to switch it
>   off" behavior is superseded by the two-mode menu; to make Files always
>   open at the storage root, pick the root as your specific folder.

> **The Pass 30 build of 1.0.8** (the earlier artifact of this same version
> — the pass that added transfer-identity integrity, race-safe ZIP
> deduplication and multi-item download recovery after network drops) is
> documented below; everything it shipped is included here.
> - **Transfer identity integrity:** a genuinely new send of a filename that
>   just completed can no longer be mistaken for the previous transfer
>   (swallowed or resurrected) — every new send, explicit Resend, and Retry
>   after FAILED/CANCELLED gets its own fresh identity immediately; the
>   duplicate-request absorption from the first 1.0.8 build is preserved.
> - **ZIP download deduplication is race-safe under concurrent requests**
>   (token→identity registered at request time; completion trusted from the
>   transfer's own terminal state).
> - **Multi-item downloads survive a Wi-Fi interruption:** a receiving batch
>   no longer burns through when the network drops — completed items stay
>   completed, interrupted items rest resumable, and the still-authorized
>   pending items continue sequentially after the connection returns, with
>   no duplicate downloads or History entries. Sequential one-at-a-time
>   concurrency and direct browser-native downloads are unchanged.

- **Duplicate-delivery fix (the "small ZIP sent twice to the iPad" bug).**
  One user-initiated transfer now guarantees one delivery and one History
  record. Root cause: the legacy download manager issues a duplicate GET
  alongside its confirmed re-request — harmless while the transfer is still
  streaming, but a small file completes in milliseconds, so the duplicate
  landed after completion and was served as a brand-new transfer (second
  delivery, second History entry). A completed transfer now absorbs its own
  late duplicate fetch with zero state change (30-second window, keyed by
  the per-send unique item identity — a genuine re-send, an explicit Resend
  or a Retry after failure keeps its own identity and record). The same
  discipline applies to the "Download as ZIP" endpoints keyed by the
  per-download selection token.
- **Send To (device selection) modal — reliable first click.** The live
  device list rebuilt its rows on every change (and unconditionally one
  second after opening), which could cancel a tap in flight mid-rebuild —
  the "first click sometimes doesn't register" report. The list now updates
  differentially: rows are added, removed, relabeled and reordered in place,
  never detached wholesale, so a press always registers on the first tap.

## Version identifiers

- versionName: **1.0.8** · versionCode: **98** · package: **com.lumidrop.x**
- Updates any 1.0.7 installation signed by the same key (no uninstall).

## Publisher checklist (before publishing)

1. **Signing — verified for this build:** the release APK is signed with the
   official backup identity (alias `lumidrop-release`; certificate SHA-256
   `1e397d74f91c4d5043d95fbfd0cb81600f721760fe3b5748f403ae611d66c95a` —
   identical to the 1.0.7 release certificate, verified with apksigner on
   the built artifact). The keystore's key is protected by the store
   password (the backup's `keyPassword` line is stale — see the 1.0.7 notes).
2. Asset name: `LumiDrop-X-v1.0.8-universal.apk` (the updater's picker).
3. Real SHA-256 of the exact signed APK in the body, on its own line. The
   1.0.8 signed release artifact's SHA-256 is
   `ec09d5f40f0c868c5a900eadd748853f428dba3dd256d928d0ba71c7f90b404d` —
   the Pass 33 build (the earlier builds' hashes: Pass 32
   `5a486fd3bb57c68cddc350d158098a6df6318f23f71974e75347d8970ade7614`,
   Pass 31
   `9ea4f8f8d36ce4836b09b5b61fba5724a994f8f10ae94c2a471c9f99db0b170f`,
   Pass 30
   `7f042280658afbce916bc260be94645a03e1487189bc1a5ad11248d0e7b1b4d4`,
   Pass 29
   `29823c9c7fd988b1e167afd9455cce45fb73c423d882f3de421df46e205ffe7f`) —
   verify it against the file you upload (any rebuild changes it).
4. Tag `v1.0.8`, published (not draft, not prerelease).
