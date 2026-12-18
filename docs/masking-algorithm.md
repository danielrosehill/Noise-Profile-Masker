# How the app profiles noise and suggests a mix

Source: `app/src/main/java/app/noiseprofilemasker/Analyzer.kt` (objects `Analyzer` and `Masking`),
`Synth.kt`, `Bands.kt`. State as of v1.0 (2026-12-18).

## Bands and units

Everything is on 30 one-third-octave bands, centres 20 Hz to 16 kHz (`Bands.CENTRES`, the standard IEC
series). Each value is **spectral density in dB** (power per Hz), relative to the loudest band, floored at
-60 dB. Density rather than band energy means:

- white noise is a flat line, pink is -3 dB/octave, brown is -6 dB/octave;
- the measured noise and the mix are on the same axis, so you can compare them directly.

## Noise colours vs. a custom mix

A noise "colour" is nothing more than one fixed slope of that curve (`Colours.ALL`):

| Colour | Slope (density) | Character |
|---|---|---|
| White | 0 dB/oct | hiss |
| Pink | -3 dB/oct | balanced, rain |
| Brown (red) | -6 dB/oct | rumble |
| Grey | 0.6 x inverse A-weighting (approximation; no single standard) | perceptually even |
| Blue | +3 dB/oct | bright |
| Violet | +6 dB/oct | very bright |

Drawing your own curve generalises this: same random-phase noise, any per-band level. A suggested mix is a
curve fitted to a recording.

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
