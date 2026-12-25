#!/bin/bash
# dac_session.sh save|restore : before and after tools/verify_fast.py. The S24 with a debug build and the DAC; the app data is saved whole and put back whole.
export ADB_SERVER_SOCKET=tcp:127.0.0.1:5057; S=adb-RZCY90BHNHH-vxtPsH._adb-tls-connect._tcp; A="/root/android-sdk/platform-tools/adb -s $S"; D=/root/appix-tools/robot/dac; mkdir -p -m 700 $D; P=app.appix.music
case $1 in
save) /root/appix-tools/robot/nonet.sh $S on; $A shell "am force-stop $P"; sleep 1; $A shell "cmd media_session volume --stream 3 --get" | grep -o 'volume is [0-9]*' | tr -dc 0-9 > $D/volume; $A exec-out "run-as $P tar czf - shared_prefs files databases 2>/dev/null" > $D/data.tgz; chmod 600 $D/data.tgz; ls -la $D | awk '{print $5,$9}'; tar tzf $D/data.tgz | wc -l;;
restore) gzip -t $D/data.tgz && [ $(tar tzf $D/data.tgz | wc -l) -gt 20 ] || { echo "BACKUP BROKEN, nothing touched"; exit 1; }; $A shell "am force-stop $P"; $A push $D/data.tgz /data/local/tmp/appix.tgz >/dev/null; $A shell "chmod 644 /data/local/tmp/appix.tgz; run-as $P sh -c 'rm -rf shared_prefs databases files && tar xzf /data/local/tmp/appix.tgz'; rm /data/local/tmp/appix.tgz; cmd media_session volume --stream 3 --set $(cat $D/volume) >/dev/null; run-as $P ls files | wc -l"; /root/appix-tools/robot/nonet.sh $S off;;
esac
