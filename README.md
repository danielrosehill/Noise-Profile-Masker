# Noise Profile Masker

An Android app for sound masking that starts from **your** noise, not a generic colour.

1. **Profile**: the phone listens for 10, 20 or 30 s and measures the noise spectrum on 30 one-third-octave
   bands (20 Hz to 16 kHz).
2. **Suggest**: it proposes a masking-noise mix shaped to that spectrum (more power where the noise is, a
   gentle broadband bed elsewhere).
3. **Shape**: drag the curve, over the measured noise, to fine-tune. Or start from a colour preset: white,
   pink, brown, grey, blue, violet.
4. **Keep**: save the mix as a named profile, with its noise recording. Save variants with "Save as".
5. **Test**: play the masking noise and the recorded noise together to hear whether the mix covers it.
6. **Export**: save the masking track (a seamless ~22 s loop) and the noise recording as WAV files to
   `Music/Noise Profile Masker`.

Playback continues with the screen off. No network access, no accounts; everything stays on the phone.

## Install

Download the APK from the [latest release](https://github.com/danielrosehill/Noise-Profile-Masker/releases/latest)
and open it on the phone. Android 10 or later.

## White, pink, brown, and a custom mix

A noise colour is one fixed slope of power against frequency: white is flat per Hz, pink falls 3 dB per
octave, brown 6 dB. This app lets you draw any curve instead, and fits one to a recording. Details, including
the suggestion heuristic and its limits, in [docs/masking-algorithm.md](docs/masking-algorithm.md).

Phone microphones are uncalibrated and most roll off in the deep bass, so the app uses the measured *shape*,
not absolute levels.

## Build

GitHub Actions builds every push (`.github/workflows/android.yml`); a `v*` tag publishes a signed APK as a
release. Forks without the signing secrets get a debug-signed APK artifact. Locally: `gradle assembleRelease`
with JDK 17 and the Android SDK (AGP 8.7.3, Kotlin 2.0.21, Gradle 8.11.1).

## Licence

MIT
