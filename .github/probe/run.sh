set -x
cd .github/probe
jar="$(ls -d "$ANDROID_HOME"/platforms/android-3[5-7]*/android.jar | sort -V | tail -1)"
mkdir -p out && javac -nowarn -d out -source 8 -target 8 -cp "$jar" T.java
"$(ls -d "$ANDROID_HOME"/build-tools/* | sort -V | tail -1)"/d8 --output out --lib "$jar" out/*.class
adb push out/classes.dex /data/local/tmp/t.dex
adb push ../../app/src/main/res/raw/motion.frag /data/local/tmp/
adb shell "CLASSPATH=/data/local/tmp/t.dex app_process /data/local/tmp T alone,left,closed,left,closed 6000"
