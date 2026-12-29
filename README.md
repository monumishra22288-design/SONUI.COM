# AURA — Android assistant starter (v1.0)

AURA's visual direction: black / neon-blue / silver holographic Arc Reactor.

## Included in this starter
- Native Android app shell and animated reactor home screen.
- Tap-to-speak using Android SpeechRecognizer.
- Text-to-speech replies (currently confirms what it heard).
- Foreground-service shell and home-screen widget provider.
- OpenAI Responses API client source.
- GitHub Actions APK build workflow.

## Important: what is and isn't complete
This is a buildable foundation, **not yet the finished always-listening assistant**.
The background service currently displays a persistent notification but does not detect either wake phrase.
To implement "AURA" and "Hey AURA", add a wake-word SDK (for example Picovoice Porcupine),
create/export two custom keyword model files for those exact phrases, add the SDK dependency,
and initialize it inside `AuraListeningService`. You must supply the SDK access key and model files.
Android versions and manufacturers may restrict microphone foreground services while locked;
the user must grant microphone/notification permissions and start the service while the app is visible.
No app can guarantee unrestricted screen-off listening on every Android device.

The AI API client is provided but is not yet wired into the voice callback. Web search, command routing,
memory, and phone-action integrations still need implementation. Lock-screen controls require a
notification/MediaSession or other approved Android surface; the service shell is not that feature.

## Build on GitHub using only your phone
1. Create a **private** repository named `AURA-AI`.
2. Upload the contents of this folder to the repository root (not the containing folder).
3. Open Actions and run the `Build AURA APK` workflow.
4. Download the `AURA-debug-APK` artifact.
5. To enable AI API calls, add a repository Actions secret named `AURA_OPENAI_API_KEY`.
   The current workflow passes it as a Gradle project property. Note: embedding a key in an APK
   is extractable; use a private backend for any public distribution.

## Current build
The workflow compiles a debug APK. The Gradle build uses JDK 17, Android Gradle Plugin 8.7.3,
Kotlin 2.0.21, and compile SDK 35.
