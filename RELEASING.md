# Releasing Sonorune

How a version of Sonorune gets from `develop` to a GitHub Release ([ADR 0018](docs/decisions/0018-packaging-and-release.md)). Only the maintainer releases. Nothing becomes public until you publish the draft in step 5.

Versions follow [Semantic Versioning](https://semver.org/). `gradle.properties` holds `x.y.z-SNAPSHOT` while developing and plain `x.y.z` for a release. The installer always gets the plain number.

## 1. Prepare `develop`

On a branch from `develop` (or as the last commits of the milestone's branch), merged into `develop` by pull request as usual:

- **Version:** set `version=x.y.z` in `gradle.properties`, without `-SNAPSHOT`.
- **Changelog:** rename `## [Unreleased]` to `## [x.y.z] - YYYY-MM-DD` (the planned release date) and add a new, empty `## [Unreleased]` above it. Start the section with a few lines for users, before its first `###` heading: those lines become the release notes, followed by a link to the full list. Add the link at the bottom of the file: `[x.y.z]: https://github.com/AllisonG399/Sonorune/releases/tag/vx.y.z`.
- **Third-party notices:** run `./gradlew :app:thirdPartyNotices` and commit `THIRD-PARTY-NOTICES.md` if it changed. The release fails otherwise.
- **SECURITY.md:** update "Supported versions" if the supported range changes.
- **Check the installer locally** (Windows, WiX 3.14): `./gradlew :app:jpackageMsi`, install `app/build/jpackage/installer/Sonorune-x.y.z.msi`, and run through the install checklist below.

## 2. Merge `develop` into `main`

`main` only ever receives releases.

```sh
git switch main
git pull
git merge --no-ff develop -m "Release x.y.z"
git push origin main
```

Wait for CI on `main` to pass.

## 3. Tag the release

```sh
git tag -a vx.y.z -m "Sonorune x.y.z"
git push origin vx.y.z
```

The tag starts `.github/workflows/release.yml`. It refuses the tag if it isn't `v` plus the version in `gradle.properties`, or isn't on `main`. On a Windows runner it then:

- builds and tests everything;
- builds the MSI;
- checks the third-party notices;
- attaches `Sonorune-x.y.z.msi` and `Sonorune-x.y.z.msi.sha256` to a **draft** release named "Sonorune x.y.z".

**If the workflow fails**, nothing is published:

- If it failed for a passing reason (for example a download error), re-run the failed job.
- If the code or docs need a fix, fix them through `develop` and `main` again, then move the tag:

```sh
git tag -d vx.y.z
git push origin :refs/tags/vx.y.z
git tag -a vx.y.z -m "Sonorune x.y.z"
git push origin vx.y.z
```

Only do this while the release is still a draft.

## 4. Check the draft

On GitHub, open **Releases** and the draft "Sonorune x.y.z":

1. **Read the notes:** the changelog summary and the install section with the SHA-256.
2. **Download the MSI and check it:** `Get-FileHash .\Sonorune-x.y.z.msi` must match the `.sha256` file.
3. **Install it** over your current version and check the essentials. If you installed a local build of this *same* version, uninstall that first: Windows doesn't install a version over itself.

   Check that:
   - it starts;
   - your history is there;
   - a played song is recorded;
   - Settings shows "Sonorune x.y.z".

## 5. Publish

Click **Edit** on the draft, check **Set as the latest release**, and click **Publish release**. A published release is final: the workflow never changes it, so a fix becomes the next version.

## 6. Back to development

On `develop`, set the next version, for example `version=x.y.(z+1)-SNAPSHOT`, in `gradle.properties` and commit it ("chore: start x.y.(z+1)").

## Install checklist

Run it on Windows with the installer from step 1 or 4. Your real history is used, so back it up first if you like (`%LOCALAPPDATA%\Sonorune`).

**Installing**

- [ ] The installer shows the MIT license and asks for permission.
- [ ] The Start menu "Sonorune" group, the desktop shortcut, and the icon are there.

**Running**

- [ ] The history and the webhook URL are unchanged, and a played song is recorded.
- [ ] Settings shows "Sonorune x.y.z · MIT license", and *Third-party notices* opens.
- [ ] A second launch brings the open window forward.
- [ ] The tray works: closing hides to the tray, and Open and Quit work.
- [ ] Start at sign-in: Sonorune starts in the tray after signing out and in, with "Keep recording" on.

**Updating and uninstalling**

- [ ] Updating over the previous version keeps the history and the settings.
- [ ] Uninstalling, with start at sign-in turned off first, removes the program and the shortcuts, and keeps `%LOCALAPPDATA%\Sonorune` and the Credential Manager token.
