# Noise Profile Masker

An Android app for sound masking that starts from **your** noise, not a generic colour.

Three screens, behind a tab bar that is always visible:

- **Mix**: the masking noise as one bar per 1/3-octave band (20 Hz to 16 kHz). Pick a starting curve, drag the
  bars, play it, save it as a named profile, export it. Starting curves: three measured presets
  (Construction, Bar bass, Construction + bar) and three noise colours (Brown, Pink, White), plus your own
  profiles. Picking one *replaces* the bars; they never combine.
- **Profile**: the phone listens for 10, 20 or 30 s, measures the noise spectrum on the same bands, suggests a
  mix shaped to it (more power where the noise is, a gentle broadband bed elsewhere) and opens it in Mix, with
  the noise shown as a red line. In Mix you can play the masker and the recorded noise together to hear whether
  it covers.
- **About**: what the bars mean, why colours are just shapes, where the presets come from.

Export writes the masking track (a seamless ~22 s loop) and the noise recording as WAV files to
`Music/Noise Profile Masker`.

Playback continues with the screen off. No network access, no accounts; everything stays on the phone.

## Install

Download the APK from the [latest release](https://github.com/danielrosehill/Noise-Profile-Masker/releases/latest)
and open it on the phone. Android 10 or later.

## White, pink, brown, and a custom mix

A noise colour is one fixed slope of power against frequency: white is flat per Hz, pink falls 3 dB per
octave, brown 6 dB. In this app a colour is only a starting curve; the bars can take any shape, and a recording
gets a curve fitted to it. Details, including
the suggestion heuristic and its limits, in [docs/masking-algorithm.md](docs/masking-algorithm.md).

Phone microphones are uncalibrated and most roll off in the deep bass, so the app uses the measured *shape*,
not absolute levels.

## Build

GitHub Actions builds every push (`.github/workflows/android.yml`); a `v*` tag publishes a signed APK as a
release. Forks without the signing secrets get a debug-signed APK artifact. Locally: `gradle assembleRelease`
with JDK 17 and the Android SDK (AGP 8.7.3, Kotlin 2.0.21, Gradle 8.11.1).

## Licence

MIT
