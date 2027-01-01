`armeabi-v7a/libdovi_bridge.so` is the unmodified GPL-3.0 build of `app/src/main/cpp/dovi_bridge.cpp`
(+ `DV7/libdovi`) taken from the official Nuvio TV 1.2.0 release APK, which was built from the same
upstream commit (b1033f1). It is shipped prebuilt only so the project builds without an Android NDK.
To build it yourself set `DOVI_BUILD_FROM_SOURCE=true` in `local.properties`.
