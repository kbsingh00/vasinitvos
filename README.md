# Vasini TV OS

A home screen for Android TV devices: a clock, local weather, a row of app tiles and a live "Ambient" sky
that follows the time of day and the weather. One APK runs on a TCL Android TV, a WZATCO projector and a
Fire TV Stick.

## Build

```
./build.sh
```

Needs the Android SDK (build-tools 35.0.1, platform 34) in `~/Library/Android/sdk`. No Gradle. Writes `Home.apk`.

The first build copies `Place.java.example` to `src/com/kb/home/Place.java`. Edit that copy to set the place the
weather, the sun and moon times and the clock are for. It is not tracked.

## Install

```
adb -s <ip>:5555 install -r Home.apk
```

On a Fire TV Stick the Home button is taken with the bundled accessibility service:

```
adb shell settings put secure enabled_accessibility_services com.kb.home/com.kb.home.HomeKeyService
adb shell settings put secure accessibility_enabled 1
```

## Layout

- `src/` the launcher (`HomeActivity`), the sky (`Sky`, `SkyView`), weather (`Weather`), the Fire TV Home-button service
- `tiles/make.py` renders the tile art into `res/drawable-nodpi`
- `wallpapers/cartoon/make.py` draws the cartoon wallpapers into `assets/walls-cartoon`
- `nflx/`, `yttv/` small shortcut apps
- `mirror.sh` switches the projector's Miracast receiver on or off

- `airplay/` the AirPlay receiver app (screen mirroring with sound)

## AirPlay receiver

```
cd airplay && ./gradlew :app:assembleDebug
```

Needs JDK 17. It is signed with the launcher's key, so build the launcher once first. The AirPlay protocol code
under `airplay/app/src/main/java/com/github/serezhka` is from Sergei Fedorov's java-airplay-lib and
java-airplay-server (MIT, licence in `licenses/`), with fixes for Android 11 and for audio packet loss.

## Fonts and marks

Urbanist and Oswald are under the SIL Open Font License; the licence texts are in `licenses/`. App names and
logos on the tiles belong to their owners and are used only to identify those apps.
