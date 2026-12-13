# Standalone VAD provenance

Source fetched by CMake from https://github.com/dpirch/libfvad.git, exact Git commit 99fd86bbb8093a8d0433db3da1d8959c1682adcc (v1.0).
Original WebRTC import commit ebd9abc1a23db8fe9acfd163155e0f9bc544b10e (upstream tools/import-commit).
Only portable C sources listed in upstream src/Makefile.am are linked; no WebRTC APM/AEC3.
LICENSE, PATENTS, AUTHORS shipped under APK assets/licenses. No proprietary Google binary.
JNI wrapper is Friday code. ARM runtime and acoustic behavior remain to be tested.
