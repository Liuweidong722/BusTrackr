@echo off
setlocal enabledelayedexpansion
rem BusTrackr Android APK build (javac + d8 + aapt2 + apksigner, no Gradle)

set ROOT=%~dp0
set TOOLS=C:\bustrackr-tools
set JAVA_HOME=%TOOLS%\jdk\jdk-21.0.13.1+2
set BT=%TOOLS%\sdk\build-tools\36.0.0
set AJ=%TOOLS%\sdk\platforms\android-34\android.jar

cd /d %ROOT%
if exist build rmdir /s /q build
if exist dist rmdir /s /q dist
mkdir build\classes build\dex build\res-out dist

echo == 1/6 javac ==
set SRC=
for /r java %%f in (*.java) do set SRC=!SRC! "%%f"
"%JAVA_HOME%\bin\javac.exe" -source 8 -target 8 -Xlint:-options -encoding UTF-8 -classpath "%AJ%" -d build\classes !SRC!
if errorlevel 1 goto :fail

echo == 2/6 d8 ==
set CLS=
for %%f in (build\classes\com\bustrackr\app\*.class) do set CLS=!CLS! %%f
call "%BT%\d8.bat" --lib "%AJ%" --min-api 26 --output build\dex !CLS!
if errorlevel 1 goto :fail

echo == 3/6 aapt2 compile ==
"%BT%\aapt2.exe" compile res\mipmap-mdpi\ic_launcher.png -o build\res-out\
"%BT%\aapt2.exe" compile res\mipmap-hdpi\ic_launcher.png -o build\res-out\
"%BT%\aapt2.exe" compile res\mipmap-xhdpi\ic_launcher.png -o build\res-out\
"%BT%\aapt2.exe" compile res\mipmap-xxhdpi\ic_launcher.png -o build\res-out\

echo == 4/6 aapt2 link ==
"%BT%\aapt2.exe" link -I "%AJ%" --manifest AndroidManifest.xml -R build\res-out\mipmap-mdpi_ic_launcher.png.flat -R build\res-out\mipmap-hdpi_ic_launcher.png.flat -R build\res-out\mipmap-xhdpi_ic_launcher.png.flat -R build\res-out\mipmap-xxhdpi_ic_launcher.png.flat -A "%ROOT%\..\public" -o build\app-unsigned.apk
if errorlevel 1 goto :fail

echo == 5/6 dex + align ==
"%JAVA_HOME%\bin\jar.exe" -uf build\app-unsigned.apk -C build\dex classes.dex
"%BT%\zipalign.exe" -f 4 build\app-unsigned.apk build\app-aligned.apk
if errorlevel 1 goto :fail

echo == 6/6 sign ==
if not exist build\keystore.jks (
  "%JAVA_HOME%\bin\keytool.exe" -genkeypair -keystore build\keystore.jks -alias bustrackr -keyalg RSA -keysize 2048 -validity 10000 -storepass bustrackr -keypass bustrackr -dname "CN=BusTrackr, OU=Mobile, O=BusTrackr, C=CN"
)
call "%BT%\apksigner.bat" sign --ks build\keystore.jks --ks-pass pass:bustrackr --key-pass pass:bustrackr --out dist\BusTrackr.apk build\app-aligned.apk
if errorlevel 1 goto :fail

call "%BT%\apksigner.bat" verify dist\BusTrackr.apk
if errorlevel 1 goto :fail

dir dist\BusTrackr.apk
echo BUILD OK
exit /b 0

:fail
echo BUILD FAILED
exit /b 1
