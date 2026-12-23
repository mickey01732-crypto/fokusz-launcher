adb shell wm size 1080x2400; adb shell wm density 450
gradle :app:connectedReleaseAndroidTest --no-daemon || true
mkdir -p out; adb logcat -d -b crash > out/crash.txt
