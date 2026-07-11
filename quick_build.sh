#!/bin/bash
set -e

SDK="/home/deekshith/Android/Sdk"
BUILD_TOOLS="$SDK/build-tools/33.0.0"
PLATFORM="$SDK/platforms/android-33"

echo "=== Manual Android Build ==="

# Create build dirs
mkdir -p build/gen build/obj build/apk

# Generate R.java
echo "Generating R.java..."
aapt package -f -m \
  -J build/gen \
  -M app/src/main/AndroidManifest.xml \
  -S app/src/main/res \
  -I "$PLATFORM/android.jar"

# Find all source files
echo "Finding source files..."
find app/src/main/java -name "*.kt" > sources.txt
find build/gen -name "*.java" >> sources.txt

# Check if kotlinc exists
if command -v kotlinc &> /dev/null; then
    echo "Compiling with kotlinc..."
    kotlinc -classpath "$PLATFORM/android.jar" \
        -d build/obj \
        @sources.txt 2>&1 | head -20 || echo "Kotlin compile had warnings"
else
    echo "kotlinc not found, Gradle is required for Kotlin"
    exit 1
fi

echo "Build process initiated..."
