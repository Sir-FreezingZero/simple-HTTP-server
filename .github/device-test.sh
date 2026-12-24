#!/bin/bash
curl -sSL https://services.gradle.org/distributions/gradle-8.14.3-bin.zip.sha256 | sed "s/^/GRADLESUM /"; echo
# Runs the on-device test and always collects its screenshots.
./gradlew --no-daemon connectedDebugAndroidTest
result=$?
adb pull /sdcard/Download/shots shots || mkdir -p shots
adb logcat -d -t 3000 > shots/logcat.txt
pip install -q pillow --break-system-packages 2>/dev/null || pip install -q pillow
python3 - <<'P'
import glob
from PIL import Image
fs=sorted(glob.glob('shots/*.png')); w=300
ims=[Image.open(f).convert('RGB') for f in fs]; ims=[i.resize((w,i.height*w//i.width)) for i in ims]
if ims:
    n=6; h=max(i.height for i in ims); o=Image.new('RGB',(n*(w+8),((len(ims)+n-1)//n)*(h+8)),'#c33')
    for k,i in enumerate(ims): o.paste(i,((k%n)*(w+8),(k//n)*(h+8)))
    o.save('sheet.jpg',quality=72)
P
echo SHEET-BEGIN; base64 -w 4000 sheet.jpg; echo SHEET-END
grep -E 'FATAL|AndroidRuntime|simplehttp.*Exception' shots/logcat.txt | tail -30
exit $result
