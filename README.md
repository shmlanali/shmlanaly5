# SHAMLAN Agent

Standalone Android device agent built for the shmlanaly5 repository.

## Current capabilities
- Android Accessibility Service for reading visible UI nodes.
- Open installed apps by their visible app names.
- Tap visible text/buttons, type into the focused field, scroll, go Back/Home, and swipe by coordinates.
- Arabic-first command input with optional Android speech recognition.
- On-screen approval overlay for high-impact actions such as sending, publishing, deleting, purchasing, payments, and sharing.
- No subscription SDK, paywall, remote API key, or cloud dependency is included.

## Build
GitHub Actions builds a debug APK on every push to the main branch. Download it from the workflow run's Artifacts section (shamlan-agent-debug-apk).

## Install and enable
1. Install the APK on Android.
2. Open SHAMLAN Agent and tap تفعيل التحكم.
3. Enable SHAMLAN Agent - التحكم بالجهاز in Android Accessibility settings.
4. Return to the app and submit a command such as:
   - افتح YouTube
   - اقرأ الشاشة
   - اضغط بحث
   - اكتب الطقس في صنعاء
   - مرر للأسفل
   - ارجع

## Safety model
Routine navigation and text entry are executed automatically after the user starts a task. High-impact actions pause and show an approval overlay. Android runtime permissions, accessibility authorization, biometrics, passwords, payment credentials, and system-owned confirmation dialogs remain under direct user control; this app does not attempt to bypass them.

## Limitations
This first build uses a local Arabic command interpreter, not a bundled large language model. Device actions depend on the target app's accessibility tree and Android version. Some apps expose limited UI metadata or block automation. This initial source is a working foundation, not a claim of parity with ZeroTap's private backend.
