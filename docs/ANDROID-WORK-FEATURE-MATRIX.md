# QEnglish Work feature acceptance matrix

22 November 2026. Scope: the project's existing features plus the approved Learn for work UI. This is not completion of every future roadmap item.

| Area included in the native app | Verification in this delivery | Still needs a handset or provider check |
| --- | --- | --- |
| Fresh application launch, first-run tour, login | Real Hilt application/activity launches in the host Android test runtime; skip reaches native login. Bilingual tour progression, persistence and replay tested. | Actual installation, session encryption/restoration after a phone restart and keyboard/lifecycle behaviour. |
| Existing email/password account, shared cloud learning records | Existing Supabase password flow and JWT bearer contract retained; the independent package is not a new learner identity. Live disposable password login, lesson save, fresh native-client retrieval and the same completion on the deployed web homepage passed. The disposable learner was then deleted. | User signs in on the phone; the protected account is never used for QA. |
| Homepage metrics, recommendation and daily plan | Bilingual rendered cases, real endpoint wiring, independent panel loads, unknown/empty/network-failure states and saved-data labels. | Network conditions and live account values on the phone. |
| Lessons, checks, quality-work paths and presentation learning | Native lesson/catalogue/path screens render; checks and static presentation blocks inspected; existing content IDs are retained. | Full course completion is not replayed for every content unit. |
| Listening and speech playback | Existing server-speech contract, encoded parameters and 200-character chunk limits retained/tested. | Audibility, device fallback voice and real provider quota on the phone. |
| Vocabulary, spaced reviews, collections, difficult words | Native due/library loads and vocabulary/report routes exercised with synthetic responses. | Long-term spaced-review scheduling is not simulated over days. |
| Local report-to-language practice | Fictional text extraction, selection and clearing tested; only selected term IDs are submitted, not raw report text. | User's own reports are deliberately excluded. |
| Adaptive assessment, resume, history and roadmap | Native question loading, option selection and submit enablement exercised; empty/sparse evidence and path bands checked. | Not a fresh 45–90-question human examination or a certified CEFR result. |
| Writing templates, local draft, static hints, explicit AI evaluation and history | Template selection, fictional example, saved-feedback display and placeholder/local-writing helpers tested. Existing explicit AI submission preserved. | No new real AI grading call in this increment. Device-only drafts are not imported from the old app. |
| Workplace conversation, model guidance, explicit AI replies and saved history | Native scenario/history loads and no-AI model practice tested. Existing record/transcribe/edit/send and feedback controls remain. | Real microphone capture, transcription and new provider replies need device/provider acceptance. |
| Speaking recognition/word-match practice | Existing native screen, permission flow and API contract retained. | No claim of acoustic pronunciation scoring. Real capture/recognition remains a handset check. |
| Progress, history, evidence, streaks and milestones | Bilingual progress/roadmap/insight screens and missing-evidence labels tested. | These are internal learning estimates, not official language certification. |
| Offline opened lessons, local drafts and queued checks | Room persistence, retry and account isolation tests pass. Sync controls remain. | Not a whole-course offline downloader or automatic transfer from the old app. |
| Daily reminders | Opt-in, disable/cancel behaviour, speech chunking and local-day/DST calculations tested. | Android notification permission, battery policy, boot rescheduling and actual delivery time on a handset. |
| Arabic/English, RTL, light/dark, large text, navigation and developer credit | 48 screen/state render cases plus targeted native UI tests, with actual pixels inspected. | Not a complete accessibility audit. |
| Independent installation and future updates | Manifest/application-ID/launcher distinction checked. Actual release APK signature verified. Encrypted signing backup downloaded, hash-checked and used for the release build. | No actual device install-over test for a future version. Future updates require this same key, package and a higher version code. |

The old `com.qenglish.app` installation is not overwritten or modified. The new `com.qenglish.work` app uses its own local storage and reminders. Cloud records use the same account; local records do not automatically move. Do not uninstall, log out of, or clear the old app to prepare for this installation.

No backend/auth/schema/Data API, content-ID, saved-progress, provider/model or payment change was made. No Play Store publication. Free-hosting cold starts and existing AI/voice quotas remain.
