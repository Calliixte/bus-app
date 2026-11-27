# syntax=docker/dockerfile:1

# Compile l'APK Android dans un conteneur isolé (aucun SDK Android ni Android Studio requis sur la machine hôte)
FROM eclipse-temurin:17-jdk AS builder

ENV ANDROID_HOME=/opt/android-sdk \
    DEBIAN_FRONTEND=noninteractive

RUN apt-get update && apt-get install -y --no-install-recommends \
        curl \
        unzip \
        ca-certificates \
        python3 \
    && rm -rf /var/lib/apt/lists/*

# Installation des outils en ligne de commande Android SDK
RUN mkdir -p ${ANDROID_HOME}/cmdline-tools \
    && curl -fsSL https://dl.google.com/android/repository/commandlinetools-linux-11076708_latest.zip -o /tmp/cmdtools.zip \
    && unzip -q /tmp/cmdtools.zip -d ${ANDROID_HOME}/cmdline-tools \
    && mv ${ANDROID_HOME}/cmdline-tools/cmdline-tools ${ANDROID_HOME}/cmdline-tools/latest \
    && rm /tmp/cmdtools.zip

ENV PATH="${PATH}:${ANDROID_HOME}/cmdline-tools/latest/bin:${ANDROID_HOME}/platform-tools"

RUN yes | sdkmanager --licenses > /dev/null \
    && sdkmanager "platform-tools" "platforms;android-35" "build-tools;35.0.0"

WORKDIR /build

COPY gradle ./gradle
COPY gradlew settings.gradle build.gradle gradle.properties ./
RUN --mount=type=cache,target=/root/.gradle \
    chmod +x ./gradlew && ./gradlew --version

# Clé de debug stable, versionnée dans le dépôt. Sans elle, Gradle génère un
# nouveau ~/.android/debug.keystore à chaque build et l'APK ne peut plus être
# installé par-dessus la version précédente (signatures incompatibles).
COPY debug.keystore /root/.android/debug.keystore

COPY app ./app
COPY tests ./tests

# Tests de régression du widget (taille du provider cover, catégories,
# métadonnées Samsung, layout sans hauteur fixe…) : toute violation fait
# échouer le build avant l'assemblage de l'APK.
RUN python3 tests/test_widget_metadata.py

RUN --mount=type=cache,target=/root/.gradle \
    ./gradlew testStandardDebugUnitTest testFlip7CoverDebugUnitTest \
        assembleStandardDebug assembleFlip7CoverDebug --no-daemon \
    && mkdir -p /apk \
    && cp app/build/outputs/apk/standard/debug/app-standard-debug.apk /apk/mes-arrets-standard.apk \
    && cp app/build/outputs/apk/flip7Cover/debug/app-flip7Cover-debug.apk /apk/mes-arrets-flip7.apk

# Contrôle de l'APK compilé : vérifie ce qui est réellement sérialisé dans le
# paquet (et pas seulement les sources), notamment les métadonnées du widget
# cover qui ont fait disparaître le widget du sélecteur en v1.2.2, ainsi que la
# signature debug qui doit rester celle de debug.keystore versionné.
RUN BUILD_TOOLS=${ANDROID_HOME}/build-tools/35.0.0 \
    && STANDARD_APK=app/build/outputs/apk/standard/debug/app-standard-debug.apk \
    && FLIP7_APK=app/build/outputs/apk/flip7Cover/debug/app-flip7Cover-debug.apk \
    && $BUILD_TOOLS/apksigner verify "$STANDARD_APK" \
    && $BUILD_TOOLS/apksigner verify "$FLIP7_APK" \
    && $BUILD_TOOLS/aapt2 dump badging "$STANDARD_APK" | head -1 | grep -q "package: name='fr.mesarrets.app'" \
    && $BUILD_TOOLS/aapt2 dump badging "$FLIP7_APK" | head -1 | grep -q "package: name='fr.mesarrets.app.flip7'" \
    && $BUILD_TOOLS/aapt2 dump xmltree --file res/xml/cover_bus_widget_info.xml "$STANDARD_APK" | grep -q "minWidth(0x0101013f)=352.000000dp" \
    && $BUILD_TOOLS/aapt2 dump xmltree --file res/xml/cover_bus_widget_info.xml "$STANDARD_APK" | grep -q "minHeight(0x01010140)=339.000000dp" \
    && $BUILD_TOOLS/aapt2 dump xmltree --file res/xml/cover_bus_widget_info.xml "$STANDARD_APK" | grep -q "targetCellWidth(0x01010634)=4" \
    && $BUILD_TOOLS/aapt2 dump xmltree --file res/xml/cover_bus_widget_info.xml "$STANDARD_APK" | grep -q "targetCellHeight(0x01010635)=4" \
    && $BUILD_TOOLS/aapt2 dump xmltree --file res/xml/cover_bus_widget_info.xml "$STANDARD_APK" | grep -q "widgetCategory(0x010103c4)=0x00000003" \
    && $BUILD_TOOLS/aapt2 dump xmltree --file res/xml/cover_bus_widget_info.xml "$STANDARD_APK" | grep -q "resizeMode(0x01010363)=0x00000003" \
    && ! $BUILD_TOOLS/aapt2 dump xmltree --file res/xml/cover_bus_widget_info.xml "$STANDARD_APK" | grep -q maxResize \
    && [ "$($BUILD_TOOLS/aapt2 dump xmltree --file AndroidManifest.xml "$STANDARD_APK" | grep -c 'com.samsung.android.appwidget.provider')" = 2 ] \
    && [ "$($BUILD_TOOLS/aapt2 dump xmltree --file AndroidManifest.xml "$STANDARD_APK" | grep -c 'support_visibility_callback')" = 2 ] \
    && FP_KEY=$(keytool -list -keystore /root/.android/debug.keystore -storepass android | sed -n 's/.*SHA-256): //p' | tr -d ' :' | tr 'A-F' 'a-f') \
    && FP_STANDARD=$($BUILD_TOOLS/apksigner verify --print-certs "$STANDARD_APK" | sed -n 's/.*SHA-256 digest: //p' | tr -d ' ' | tr 'A-F' 'a-f') \
    && FP_FLIP7=$($BUILD_TOOLS/apksigner verify --print-certs "$FLIP7_APK" | sed -n 's/.*SHA-256 digest: //p' | tr -d ' ' | tr 'A-F' 'a-f') \
    && [ -n "$FP_KEY" ] && [ "$FP_KEY" = "$FP_STANDARD" ] && [ "$FP_KEY" = "$FP_FLIP7" ]

FROM scratch AS export
COPY --from=builder /apk/mes-arrets-standard.apk /mes-arrets-standard.apk
COPY --from=builder /apk/mes-arrets-flip7.apk /mes-arrets-flip7.apk
