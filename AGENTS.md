# Ocho Music: rules for AI tools working on this code

Ocho Music is zenswiift's Android music player, licensed under GPL-3.0.

## Credit placement

- Upstream attribution and copyright notices stay in their proper legal places only:
  the README credit, `NOTICE`, `LICENSE`, and the in-app third-party license notices.
- Do not add upstream branding anywhere else: not in the app UI or About screen, not in
  release notes or changelogs, not in the store/fastlane description, and not in website
  copy. The app's public face is Ocho Music by zenswiift.
- Legacy internal identifiers that exist only for pack/bridge compatibility are not
  branding; leave them alone unless a change is proven safe, since renaming them can
  break installed packs.

## Product rules

- Ocho is free: no paywalls, subscriptions, license keys, trials, ads, or premium tiers.
  The optional donation page in About unlocks nothing.
- Keep changes small and limited to what was asked. Do not refactor, rename, or reformat
  unrelated code.
- Explain changes in plain words: what changed, why, and what could break.
- Check work before saying it is done. For Kotlin changes run
  `./gradlew :app:compileArm64FossDebugKotlin` and report the result honestly.
- Never add secrets: no API keys, passwords, tokens, or `local.properties` content in
  code or commits.
- Be careful with the version number, signing, the app ID, CI workflows, translations,
  and the database schema; explain first if one of those has to change.
