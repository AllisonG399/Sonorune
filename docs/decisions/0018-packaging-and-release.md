# 0018 – Packaging and the first release

- **Status:** Accepted
- **Date:** 2026-12-04

## Context

M10 turns Sonorune into something people install, not run from source: an installer with a Start menu entry and desktop shortcut, Java included, and the first GitHub Release. CLAUDE.md planned `jpackage` (part of the JDK) and left open whether Sonorune needs Java modules (JPMS), whether it starts at login (deferred by ADR 0012), code signing, and third-party notices.

`jpackage` in Java 21 builds an MSI installer with the WiX Toolset 3.x, which must be installed on the machine that builds it. It can't build for another operating system than the one it runs on. Sonorune keeps its data in `%LOCALAPPDATA%\Sonorune` (ADR 0003, `AppDataPaths`).

## Decision

**Installer**

- **Windows only, as an MSI** built by `jpackage` (Java 21) with WiX Toolset 3.14 (decided by the maintainer, 2026-12-04). macOS and Linux packages can come later, built on their own systems by the release workflow; they aren't offered untested.
  - *WiX 3 although it is out of support (recorded 2026-12-04, at the maintainer's question):* the WiX maintainers (FireGiant) ended community security fixes for WiX v3 and v4 on 2025-02-06, and for v5 in February 2026; newer major versions exist. We stay on WiX 3.14.1 for now:
    - **jpackage 21 only works with WiX 3.** Support for WiX v4 and v5 came with jpackage in JDK 24 (JDK-8319457), with no backport to JDK 21 found.
    - **The risk is small.** WiX is a build tool here: it runs only on the build machine or GitHub's runner, on files from this repository, and isn't part of what users install. Installing, updating, and uninstalling are done by Windows Installer, which Windows Update keeps patched. Sonorune builds a plain MSI and doesn't use WiX's "Burn" setup bundles, where recent WiX v3 vulnerabilities were reported. The release workflow downloads exactly WiX 3.14.1 and checks it against a pinned SHA-256.
    - **When this changes:** when Sonorune moves to the next Java LTS (Java 25), whose jpackage supports newer WiX, switch WiX with it, and re-run the install checklist (`RELEASING.md`). Running jpackage from a newer JDK only for packaging was possible but not worth the risk right before the first release.
- **Version 0.1.0**, the first public release. The version comes from `gradle.properties`; development builds are `x.y.z-SNAPSHOT`, and the installer uses the numeric `x.y.z`, as MSI requires.
- **For all users, in `C:\Program Files\Sonorune`** (`--install-dir Sonorune`). Windows asks for permission ("Do you want to allow this app to make changes?") once per install or update. The program is kept well apart from each user's *data* folder, `%LOCALAPPDATA%\Sonorune`: an uninstall removes the install folder, and the two must never be the same.
  - *Changed during M10 (2026-12-04):* the first plan was a per-user install to `%LOCALAPPDATA%\Programs\Sonorune`, without administrator rights. `jpackage` 21 doesn't register the in-between `Programs` folder for removal, so Windows Installer's ICE64 check rejects that installer. A per-user install one level deep (`%LOCALAPPDATA%\Sonorune App`) would build, but would sit right next to the data folder `%LOCALAPPDATA%\Sonorune` under a confusingly similar name. The maintainer chose Program Files.
- **Your data is never touched by installing, updating, or uninstalling;** the installer doesn't refer to it at all (checked by decompiling the MSI with WiX's `dark`). The history, covers, settings, logs, backups, and pending plays stay in `%LOCALAPPDATA%\Sonorune`; the token stays in Credential Manager. Uninstalling leaves them; the README says how to delete them by hand.
- **Updates:** a fixed upgrade code, `6696b4f3-9458-4f6c-b0b1-f6d8c889acb5`, so a newer installer replaces the installed version in place. It must never change.
- **Shortcuts:** a Start menu entry in a "Sonorune" group and a desktop shortcut, with the logo as a Windows icon. The build makes the `.ico` from `images/logo.png` (`./gradlew :app:windowsIcon`), so it always matches the logo: seven sizes from 16 to 256 px, as 32-bit bitmaps with transparency up to 128 px and PNG at 256 px. That is the standard layout; PNG at the smaller sizes broke Windows' older icon reader in a test.
- **Metadata:** name "Sonorune", vendor "Allison Golden", the MIT license shown during installation, and a short description.

**Runtime**

- **No JPMS for now.** Sonorune stays on the class path, started by `Launcher` (which doesn't extend `Application`, so JavaFX loads from the class path). `jpackage` supports this fully. Modules would add work and risk for no user-visible gain; revisit only if a real need appears.
- **A trimmed Java runtime:** `jlink` builds a runtime with only the JDK modules Sonorune needs, found with `jdeps` and listed in the build, so the installer stays small. JavaFX's Windows jars (with their native parts) ship on the class path.
- **Plain Gradle tasks** run `jlink` and `jpackage` from the JDK; no packaging plugin is added.

**Start at login** (completes ADR 0012)

- A setting, **"Start Sonorune when I sign in to Windows"**, off by default. It writes a value named `Sonorune` under the user's `HKEY_CURRENT_USER\Software\Microsoft\Windows\CurrentVersion\Run` key, pointing at the installed `Sonorune.exe`, and removes it when turned off. No administrator rights are needed. The registry is written through `jna-platform`, which is already bundled (ADR 0017).
- Started at login with "Keep recording when the window is closed" on, Sonorune starts quietly in the system tray; otherwise it opens its window.
- Only the installed app offers the setting; when run from source, it is shown as unavailable.
  - *How (step 6, 2026-12-04):* the value is `"C:\Program Files\Sonorune\Sonorune.exe" --login`. The installed app is recognised by the `jpackage.app-path` property that jpackage's launcher sets (checked in the packaged app: it reaches the process that owns the window). `infrastructure.startup` holds the registry code; `jna-platform` is now declared directly, at the version java-keyring already brings (5.13.0), so nothing new is bundled.
  - The registry is the only record: the setting isn't kept in `sonorune.properties`, so it always shows what Windows will really do. Windows' Startup apps settings and Task Manager turn an entry off without deleting it, by writing a record under `...\Explorer\StartupApproved\Run`; Sonorune shows that as off with a note, and turning the setting on in Sonorune removes the record. Turning it off removes both values.
  - If the value points at another location (Sonorune was installed elsewhere before), it is corrected when Settings reads it.
  - A start at sign-in while Sonorune is already running leaves the running one alone (no window pops up). With the background setting on and a system tray available, the window stays hidden; if the settings can't be read, the window opens, so Sonorune never runs out of sight without a tray icon.
  - Tests use a fake registry. A check against the real registry, with a throwaway value name that it removes again and that points at a program that doesn't exist, runs only on request: `./gradlew :infrastructure:test --tests "*SystemStartupRegistryCheckTest" -PstartupCheck`. *Run on 2026-12-04 on Windows 11:* passed, nothing left behind.

**Third-party notices**

- `THIRD-PARTY-NOTICES.md` lists every bundled library with its license and copyright notice, including JavaFX and the Java runtime (GPL 2 with the Classpath Exception) and the libraries of ADR 0017. A build task (`./gradlew :app:thirdPartyNotices`) generates it from the libraries' metadata, so it stays correct when a version changes; it ships inside the installed app and is kept in the repository.
  - *How (step 5, 2026-12-04):* the version, license names, and project page come from each library's POM, following parent POMs (java-keyring, dbus-java, logback, and Jackson declare their license only there). The license and notice texts come from the files inside each jar (`META-INF/LICENSE`, `NOTICE`, and similar); a text shared by several libraries is printed once. Six jars carry no such file (dbus-java, java-keyring, secret-service, hkdf, logback, JavaFX): their upstream license text, taken at the bundled version, is kept in `app/src/packaging/notices/<group>.txt`. The build fails if a library has neither, so a new library can't ship without its notice. No plugin is added: the task is a few dozen lines in `app/build.gradle.kts`.
  - The Java runtime's own licenses and third-party notices are the `legal` folder `jlink` puts in `runtime\legal`; the notices file points there instead of copying them.
  - The installed copy is `C:\Program Files\Sonorune\app\THIRD-PARTY-NOTICES.txt`, plain text so Windows opens it in Notepad. A "Third-party notices" link under the version line in Settings opens it; when Sonorune runs from source there is no such file, and the link is hidden.

**Code signing**

- **Not for 0.1.0.** On first install, Windows SmartScreen may show "Windows protected your PC" with "More info → Run anyway"; the README says so plainly. Options for later: a free code-signing programme for open-source projects (for example SignPath Foundation) or a paid service.

**Release**

- A GitHub Actions workflow, started by pushing a version tag (`v0.1.0`), builds the MSI on a Windows runner (installing WiX there) and attaches it with its SHA-256 checksum to a **draft** GitHub Release. The maintainer reviews and publishes it; nothing becomes public by itself.
- Releases come from `main`: the maintainer merges `develop` into `main` and tags it (`RELEASING.md`).
  - *How (step 8, 2026-12-04):* `.github/workflows/release.yml`. The **installer** job runs on `windows-latest` with read-only access. It checks that the tag is `v` plus the version in `gradle.properties` (no `-SNAPSHOT`) and that the tagged commit is on `main`. It installs WiX 3.14.1 from the official release zip, checked against a pinned SHA-256, runs `build` (all tests, on Windows) and `:app:jpackageMsi`, and checks that the committed `THIRD-PARTY-NOTICES.md` is current (ignoring the exact runtime version, which comes from the runner's JDK). It then writes `Sonorune-<version>.msi.sha256` in `sha256sum` format.
  - The **release** job is the only one with write access. It creates the draft with the CHANGELOG's section for the version, plus install notes (the SmartScreen warning and the checksum), and attaches the two files. Run again for the same tag, it updates the draft; it refuses to touch a release that is already published.
  - Started by hand ("Run workflow"), it only builds the installer as a downloadable artifact (kept 14 days), as a dry run; no release is created. The checks live in `.github/scripts/*.ps1`, so they can be run locally.

## Verification

*Installed and checked by the maintainer on 2026-12-04, Windows 11* (`Sonorune-0.1.0.msi`, then a test `0.1.1` installer built with `-Pversion=0.1.1-SNAPSHOT`): the installer showed the MIT license and asked for permission ("Unknown publisher", as expected without signing); the Start menu group, desktop shortcut and icon appeared; the installed app showed the existing history and webhook URL and recorded new plays; the version line read 0.1.0 and the third-party notices opened; a second launch brought the open window forward; the tray worked; start at sign-in started Sonorune quietly in the tray after signing out and in; the 0.1.1 installer updated in place, keeping the history and the start-at-login setting; uninstalling removed the program and shortcuts and kept the data folder and the token.

## Consequences

- Building an installer needs Windows and WiX Toolset 3.14; `./gradlew build` itself doesn't, so CI keeps working on Linux.
- The installer is built with a WiX version that no longer gets community security fixes, until the move to Java 25 (see above).
- `Sonorune.exe` (jpackage's launcher) starts the app as a second `Sonorune` process that owns the window; closing the app ends both.
- The installer includes a Java runtime (tens of megabytes); in return, users install nothing else.
- Unsigned installers get a SmartScreen warning until signing is added.
- The upgrade code and the install folder are permanent: changing either would break updates.
- Installing or updating needs permission from an administrator account once; running Sonorune doesn't.
- A `Run` registry value (it is per user even though the program is installed for all users) left behind by an uninstall (if the setting was on) points at a missing program; Windows ignores it. The README tells users to turn the setting off before uninstalling.
