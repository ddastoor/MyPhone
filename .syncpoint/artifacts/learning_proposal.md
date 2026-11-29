# Learning Proposal: Auto Commit, Push & GitHub Release for MyPhone

## 1. Classification & Rationale

- **Target Type:** Workspace Rule (`AGENTS.md` — new file at [`/home/dastoor/Projects/MyPhone/AGENTS.md`](file:///home/dastoor/Projects/MyPhone/AGENTS.md))
- **Scope:** Project-only (`/home/dastoor/Projects/MyPhone` and subdirectories). Global config (`~/.gemini/config/`) is untouched.
- **Schema & Budget Compliance:**
  - Per the Antigravity customization rules spec, a standalone `AGENTS.md` at repository root uses plain Markdown with **no YAML frontmatter** and applies unconditionally whenever operating in this project.
  - Size is ~1.6 KB — well under the `24,000`-byte per-file cap and `20,000`-token aggregate rules budget.
- **Why a Rule (instead of a Skill):**
  - Skills use progressive disclosure and only activate when the prompt resembles a specific workflow.
  - Because you requested that **every** change in this project automatically result in committing, pushing, and creating a new release (without needing to remind the agent each time), an always-on workspace rule is the right mechanism, delegating the build/alignment/signing steps to [`publish-release.sh`](file:///home/dastoor/Projects/MyPhone/scripts/publish-release.sh).

> [!NOTE]
> No workspace or configuration files have been modified yet. [`AGENTS.md`](file:///home/dastoor/Projects/MyPhone/AGENTS.md) will only be written after your approval.

---

## 2. Proposed New File: `/home/dastoor/Projects/MyPhone/AGENTS.md`

````markdown
# MyPhone Workspace Rules

## Automatic Commit, Push & GitHub Release After Changes

Whenever you complete a code, UI, resource, build, or behavior change in this project (`/home/dastoor/Projects/MyPhone`), automatically test, commit, push, and publish a new GitHub Release without waiting to be asked — unless the user explicitly asks not to commit/release yet, or the request is read-only (questions, explanations, or unapproved `/learn` / plan reviews).

### Required Release Sequence
1. **Bump Synced Version (`version.properties`):**
   - Increment `VERSION_CODE` by `1` in `version.properties`.
   - Bump `VERSION_NAME` using semantic versioning (`x.Y.0` for new features/enhancements, `x.y.Z` for bug fixes/small tweaks, unless the user specifies a version).
   - Keep version references in `README.md` (and any test count note if tests were added/removed) synced with `VERSION_NAME`. `BuildConfig.VERSION_NAME` must remain displayed on the main screen badge and in Settings → About.
2. **Test, Build, Align & Sign APK:**
   - Run `./scripts/publish-release.sh` and confirm:
     - `./gradlew testDebugUnitTest assembleRelease` passes 100% of unit and Robolectric Compose UI tests.
     - `dist/MyPhone-v<VERSION_NAME>.apk` matches `versionCode` and `versionName` via `aapt2`, passes 16 KB `zipalign`, and verifies v1/v2/v3 signatures via `apksigner`.
   - Stop and fix any failure; never commit or publish a broken build.
3. **Stage, Commit & Push (`main`):**
   - Verify `git status --short` never stages `keystore/`, `local.properties`, `*.apk`, `*.idsig`, or `dist/`.
   - Commit all relevant source, test, `version.properties`, and doc changes with a concise commit message and run `git push origin main`.
4. **Tag & Publish GitHub Release:**
   - Create and push annotated tag `v<VERSION_NAME>` (`git tag -a v<VERSION_NAME> -m "Release v<VERSION_NAME>" && git push origin v<VERSION_NAME>`).
   - Publish the GitHub Release attaching `dist/MyPhone-v<VERSION_NAME>.apk` (`gh release create v<VERSION_NAME> dist/MyPhone-v<VERSION_NAME>.apk --repo ddastoor/MyPhone --title "Phone v<VERSION_NAME>" --notes "..."`), including release highlights and the APK SHA-256 checksum.
   - Verify the live release and uploaded APK asset with `gh release view v<VERSION_NAME> --repo ddastoor/MyPhone --json tagName,name,url,assets`.
````

---

## 3. Confirmation Questions

Before applying this change, please confirm:
1. Should `/home/dastoor/Projects/MyPhone/AGENTS.md` be created as written (including the automatic `x.Y.0` / `x.y.Z` semantic version bump rule)?
2. Should `AGENTS.md` be **committed and pushed to `main`** (without cutting a new APK release just for adding the rule file) or added to [`.gitignore`](file:///home/dastoor/Projects/MyPhone/.gitignore) so it stays local-only on this machine?
