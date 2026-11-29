# cyberNAV next

cyberNAV rebuilt as its own app on OsmAnd's back end only. OsmAnd supplies the engine room; every screen is ours.

| From OsmAnd (GPLv3) | Ours |
| --- | --- |
| `OsmAnd-java`: offline routing, map file reading, search | Every screen, the HUD, gestures, camera |
| OsmAnd-core: the OpenGL map engine (shader-patched for wireframe buildings, `osmand-skin/core/patch_core.py`) | Map style (`osmand-skin/recolor.py`), map downloads, (later) guidance, voice, Android Auto |
| `PlatformUtil.java` (logging shim, copied at build time) | |

Nothing from OsmAnd's app (`net.osmand.plus.*`) is in the APK; CI checks this. There are no regex patches: OsmAnd's code is used unchanged, so its UI can never fight ours.

## Build

CI only (`.github/workflows/next.yml`): checks out OsmAnd at the commits in `osmand-skin/versions.env`, adds this folder as the module `:CyberNavNext`, builds `assembleRelease`, publishes the prerelease `next-latest`. App id `net.faradaymicrosystems.cybernav.next`, so it installs next to cyberNAV.

Test builds are signed with the prototype's throwaway key (`android/debug.keystore`). The Google Play build will get a private key.

## How to test the engine test

1. Install `cyberNAV-next.apk` from the `next-latest` release (allow installs from your browser if asked). Allow location.
2. Tap **MAPS**, type part of your region (e.g. `QUEENSLAND`), tap it. Wait for `READY` (the status line shows the download %).
3. You should see the black map with green roads and green wireframe buildings, tilted 45°.
4. **Long-press** somewhere a few km away. A yellow route should appear, with km and minutes at the bottom.
5. Go for a drive (as a passenger, or with the phone mounted): the map should follow you and turn with the road.

## Files

- `src/.../MapEngine.java`: the engine set up for the cyberNAV look (maps → styled layer + 3D buildings).
- `src/.../Router.java`: offline car routing with OsmAnd's router.
- `src/.../MapPacks.java`: map list and download from OsmAnd's map server.
- `src/.../HudView.java`: the HUD drawn over the map.
- `src/.../MainActivity.java`: the screen, GPS follow, gestures.
- `tools/engine_style.py`: puts the cyberNAV style into the engine's resource bundle.
