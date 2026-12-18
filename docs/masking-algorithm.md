# How the app profiles noise and suggests a mix

Source: `app/src/main/java/app/noiseprofilemasker/Analyzer.kt` (objects `Analyzer` and `Masking`),
`Synth.kt`, `Bands.kt` (objects `Bands`, `Colours`, `Presets`), `BarsView.kt`. State as of 2026-12-18 (after v1.0:
bar editor, tabs, measured presets).

## Bands and units

Everything is on 30 one-third-octave bands, centres 20 Hz to 16 kHz (`Bands.CENTRES`, the standard IEC
series). Each value is **spectral density in dB** (power per Hz), relative to the loudest band, floored at
-60 dB. Density rather than band energy means:

- white noise is a flat line, pink is -3 dB/octave, brown is -6 dB/octave;
- the measured noise and the mix are on the same axis, so you can compare them directly.

## Starting curves (`Presets.ALL`)

The mix is one curve. A preset or colour is only a starting curve: picking one replaces the bars, nothing
stacks or layers. Grey, blue and violet were removed after v1.0 (blue and violet are useless for masking; grey
was an approximation that confused more than it helped).

| Preset | Shape | Source |
|---|---|---|
| Construction | peak 31.5-50 Hz, falling away above 100 Hz | measured (below) |
| Bar bass | peak 80-125 Hz | measured |
| Construction + bar | flat 31.5-100 Hz | union of the two |
| Brown | -6 dB/oct | colour |
| Pink | -3 dB/oct | colour |
| White | 0 dB/oct | colour |

The three measured presets come from the author's older private app (`danielrosehill/Noise-Masking-Profiles`,
`android/app/src/main/java/app/noisemasking/Profiles.kt`): bedroom recordings with the window shut, AT2020 +
Behringer UM2, 28-29 Nov 2026 (construction rock breaking: leaks 31-63 Hz, strongest 50 Hz; bar kick drum:
100 Hz, peaks 80-125 Hz). That app stored 15 values for 20-500 Hz plus one "> 500 Hz" value at 630 Hz falling
6 dB/octave above; `Presets.measured` expands that to the 30 bands. Same unit (dB of spectral density), so the
values carry over unchanged. Synthesis in both apps is identical, so the presets sound the same as before.

## Editor frame (`Bands.fit`, `BarsView`)

The bars are stored with the loudest band at -12 dB (`Bands.HEAD`) on a -60..0 scale, and labelled relative to
it: the loudest band reads 0 and there is +12 dB of headroom above, so any band can be pushed past the current
loudest. On release the curve is re-fitted (loudest back to 0). Absolute level is irrelevant because synthesis
normalises loudness; only the shape is heard. Saved profiles hold the fitted values; older saves (loudest at
0 dB) are re-fitted on load, so no migration is needed.

## Profiling

1. `Recorder`: 10/20/30 s mono, 48 kHz, 16-bit. Source `UNPROCESSED` if the phone reports
   `PROPERTY_SUPPORT_AUDIO_SOURCE_UNPROCESSED`, else `VOICE_RECOGNITION` (least processed of the rest). The
   first 0.5 s is dropped. Playback is stopped first so the masker isn't recorded.
2. `Analyzer`: Welch PSD, 8192-point Hann window, 50 % overlap; mean density per band in dB re full scale/Hz.
   Bands with no FFT bin (only 20 Hz at df = 5.86 Hz) take the nearest bin.
3. Phone mics are uncalibrated and many roll off below ~50-100 Hz even on the unprocessed source, so absolute
   levels are meaningless and the lowest bands read low. Shape above ~80 Hz is reliable on most phones.

## Suggestion heuristic (`Masking.suggest`)

1. **Spreading envelope.** For each mix band b: `max over noise bands j of (noise[j] - skirt)`, where
   `skirt = 3 dB per band (9 dB/oct)` when b is below j and `6 dB per band (18 dB/oct)` when b is above j.
   Masking spreads upward in frequency, so energy a little below a noise band helps more than energy above it.
2. **Bed.** `max(envelope, peak - 24 dB + pink slope)` so the result is broadband noise, not a hum.
3. Normalise to 0 dB at the loudest band, round to 1 dB.

This is a heuristic, not a psychoacoustic model. It is a starting point for dragging, not an answer.

## Synthesis (`Synth.make`)

Per FFT bin (2^20 bins, 48 kHz, ~21.8 s): magnitude from the curve (linear in dB over log-frequency between
band centres; 24 dB/octave roll-off below 20 Hz and above 16 kHz; nothing below 10 Hz or above 20 kHz),
random phase, one inverse FFT. The result is periodic by construction, so the loop has no seam. Left/right
are independent noises packed into the real and imaginary parts of one complex IFFT. Output normalised to
-20 dBFS RMS (peak-limited at -0.4 dBFS), so all mixes play at similar loudness.

## Playback (`Engine`)

One stereo AudioTrack mixes the masking loop and, optionally, the recorded noise (levelled to -20 dBFS RMS,
looped), so you can hear whether the mix covers the noise. Volume sliders are squared for a more even feel.
A regenerated mix crossfades in over 100 ms. A `mediaPlayback` foreground service keeps it running with the
screen off.
