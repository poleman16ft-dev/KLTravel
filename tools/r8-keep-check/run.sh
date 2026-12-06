#!/usr/bin/env bash
# 5.3.1: proves app/proguard-rules.pro keeps enough of javax.mail (email import) and Tink (encrypted settings).
# Runs the same R8 that AGP 8.7.3 uses over Harness + the real libraries with the app's rules, then:
#   - reads a test mailbox (GreenMail: IMAP and IMAPS, multipart, HTML, forwarded mail, server search)
#   - reads Tink keysets/ciphertexts made by the full library, and the other way round.
# Needs the Gradle cache filled (run ./gradlew test once). Usage: tools/r8-keep-check/run.sh
set -euo pipefail
cd "$(dirname "$0")"; ROOT=../..; W=$(mktemp -d); C=~/.gradle/caches/modules-2/files-2.1
f(){ find $C -name "$1" ! -name '*sources*' | head -1; }
AM=$(f android-mail-1.6.7.jar); AA=$(f android-activation-1.6.7.jar); TK=$(f tink-android-1.8.0.jar); GS=$(f gson-2.10.1.jar); EP=$(f error_prone_annotations-2.28.0.jar)
GM=$(f greenmail-1.6.15.jar); JM=$(f jakarta.mail-1.6.7.jar); JA=$(f jakarta.activation-1.2.1.jar); SL=$(f slf4j-api-1.7.36.jar); B=$(f builder-8.7.3.jar)
OPT=$(find $ROOT/app/build/intermediates/default_proguard_files -name 'proguard-android-optimize.txt-*' | head -1)
javac -d $W/h -cp $AM:$AA:$TK:$EP Harness.java; javac -d $W/s -cp $GM:$JM:$JA Srv.java; (cd $W/h && jar cf ../h.jar *.class)
unzip -p $TK META-INF/proguard/protobuf.pro > $W/tink.pro
java -cp $B com.android.tools.r8.R8 --release --classfile --output $W/shrunk.jar --lib "$JAVA_HOME" \
  --pg-conf $OPT --pg-conf $ROOT/app/proguard-rules.pro --pg-conf $W/tink.pro --pg-conf harness.pro $W/h.jar $AM $AA $TK $GS $EP 2>/dev/null
mkdir $W/r && (cd $W/r && for j in $AM $AA; do unzip -qo $j 'META-INF/*' -x 'META-INF/MANIFEST.MF' 'META-INF/maven/*'; done; jar uf ../shrunk.jar META-INF)
java -cp $W/s:$GM:$JM:$JA:$SL Srv > $W/srv.log 2>&1 & SRV=$!; trap 'kill $SRV' EXIT
for i in $(seq 60); do grep -q READY $W/srv.log && break; sleep 1; done
java -cp $W/shrunk.jar Harness mail 127.0.0.1 3143 false
java -cp $W/shrunk.jar Harness mail 127.0.0.1 3993 true
java -cp $W/h.jar:$AM:$AA:$TK:$GS:$EP Harness tink write $W/k1; java -cp $W/shrunk.jar Harness tink read $W/k1
java -cp $W/shrunk.jar Harness tink write $W/k2; java -cp $W/h.jar:$AM:$AA:$TK:$GS:$EP Harness tink read $W/k2
echo "R8 keep check: OK"
