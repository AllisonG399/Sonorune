# Third-party notices: hand-kept texts

`./gradlew :app:thirdPartyNotices` builds `THIRD-PARTY-NOTICES.md` from the bundled libraries'
own metadata (ADR 0018): the version and license from each library's POM, and the license and
notice files inside its jar.

Some jars carry no license or notice file. For those, this folder holds the upstream text, named
after the Maven group (`<group>.txt`), or `<group>.<artifact>.txt` when one artifact of a group
needs its own. The build fails if a bundled library has neither, so a new library can't ship
without its notice.

Copy each text from the library's repository at the bundled version's tag, and update it when the
version changes.
