# Roadmap
1. Web: connect to a live Supabase + backend, add component/E2E tests, vocabulary + history screens - NEXT
2. Expand item bank (target 15+ per skill), add listening (TTS) and speaking (STT) items
3. Lessons/exercises content for Paths A-D; weekly/monthly reassessment scheduler
4. Conversation (text, then voice), pronunciation feedback
5. Analytics, readiness score, exportable reports
6. Android app (Compose, Room offline, sync via client_id)
7. Security audit, load test, deployment docs

### Android preview follow-up
- Run the supplied APK on a real Android phone, verify login, keyboard/back, assessment resume, web/Android sync, microphone, TTS and offline recovery.
- Stable release signing and release hardening before wider distribution.
- Extend offline downloading/background sync/conflict recovery and UI coverage beyond login.
- Add reminders, full analytics/report exports, account privacy controls and remaining master-spec features.
- Production auth emails still need custom SMTP / Send Email hook. No email flows added in Android preview.
