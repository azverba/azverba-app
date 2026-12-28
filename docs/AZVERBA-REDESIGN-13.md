# Azverba 0.13 interface update

## Scope
The existing Next.js web and Kotlin/Compose Android clients use a shared petrol, lime and sage identity. Azverba is a display name only. Application ID com.qenglish.work, namespace com.qenglish.app, endpoints, auth/session logic, stored preference keys, lesson/module/vocabulary identifiers and signing configuration are preserved.

## Implemented
- Four direct destinations: Today, Learn, Practice and Progress. Account/settings is outside primary navigation.
- Today puts its real next-lesson recommendation first. Existing daily data, history, plans and workplace paths remain.
- Learn uses module grouping, clear lesson/review treatment and existing ordering. Native groups show saved completion counts, not assessed-level claims.
- Lesson presentation gains clearer reading/check sections without changing answers or completion calls.
- Practice groups existing tools into Write, Speak, Listen, Investigate and Apply. No provider or practice engine was replaced.
- Progress surfaces existing learning analytics, assessment, reports and roadmap, without fabricated metrics.
- Creator welcome uses the supplied unmodified photo, circular and centered. Existing first-launch/replay state is preserved.
- Shared typography, light/dark colors, borders, input/button styles and navigation apply across old routes too.
- Original geometric mark, web icon/favicon, Android adaptive foreground/background and monochrome layer.

## Verification
- Current source parity checked against main cf47a496 before implementation: all339 tracked blobs reconciled.
- Web TypeScript and production build pass. First full isolated run:90 route/layout combinations. Final core run after visual corrections:18 combinations, no overflow or script errors.
- Nonlocal requests in visual QA were intercepted with existing synthetic fixtures. No production learner account was used or changed.
- Six existing TypeScript state/content parity groups pass: sentence coach, failure analysis, inspection, investigation, handoff and systems.
- Native UI and standalone identity tests pass with bounded-memory build configuration. Welcome dialog was separately captured and inspected after correcting test capture to use its own window.
- Kotlin debug and release compilation checked. Release APK signing and deployment verification are recorded separately at delivery, not implied by this source document.

## Limits
This is a client presentation/navigation release, not new curriculum or evidence of mastery. Existing unavailable-provider states remain unavailable. No live paid AI/audio calls or physical handset installation/listening acceptance were performed. No backend, schema or content file changes. Existing learner history is preserved by leaving its IDs, endpoints and storage behavior unchanged; production records were not probed to manufacture a QA claim.
